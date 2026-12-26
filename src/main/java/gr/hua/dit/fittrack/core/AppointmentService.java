package gr.hua.dit.fittrack.core;

import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import static gr.hua.dit.fittrack.core.Rule.require;
import static gr.hua.dit.fittrack.core.AvailabilityService.ACTIVE;

@Service
@Transactional
public class AppointmentService {
    private final Access access;
    private final AvailabilityService hours;
    private final AppointmentRepository bookings;
    private final CalendarSyncRepository syncs;
    private final int limit;

    AppointmentService(Access access, AvailabilityService hours, AppointmentRepository bookings,
                       CalendarSyncRepository syncs, @Value("${fittrack.max-active:3}") int limit) {
        this.access = access;
        this.hours = hours;
        this.bookings = bookings;
        this.syncs = syncs;
        this.limit = limit;
    }

    public record View(long id, long athleteId, long trainerId, Instant start, Instant end,
                       String status, String notes, String syncStatus) {}

    private View view(Appointment b) {
        return new View(b.id,b.athlete.userId,b.trainer.userId,b.startTime,b.endTime,
            b.status,b.trainerNotes,access.get(CalendarSync.class,b.id).status);
    }
    public List<View> mine() {
        Account a = access.me();
        var rows = a.role.equals("USER") ? bookings.findByAthleteUserIdOrderByStartTime(a.id)
            : bookings.findByTrainerUserIdOrderByStartTime(a.id);
        return rows.stream().map(this::view).toList();
    }
    public View one(long id) {
        Account a = access.me();
        Appointment b = access.get(Appointment.class,id);
        require(a.id.equals(b.athlete.userId) || a.id.equals(b.trainer.userId),403,"FORBIDDEN");
        return view(b);
    }

    void precheck(long trainer, Instant start) {
        access.role("USER");
        access.get(Trainer.class,trainer);
        require(start != null && start.isAfter(Instant.now()),400,"INVALID_START");
    }

    // Called through the Spring proxy by BookingFlow. No HTTP inside this transaction.
    ExternalCalendarPort.Job reserve(long trainerId, Instant start) {
        Athlete u = access.lock(Athlete.class,access.role("USER"));
        Trainer t = access.lock(Trainer.class,trainerId);
        Instant now = Instant.now();
        require(start != null && start.isAfter(now),400,"INVALID_START");
        Instant end = start.plusSeconds(3600);
        require(bookings.countByAthleteUserIdAndStatusInAndEndTimeAfter(u.userId,ACTIVE,now) < limit,
                409,"ACTIVE_LIMIT");
        require(hours.windows(trainerId).stream().anyMatch(w -> w.covers(start,end)),409,"OUTSIDE_HOURS");
        for (Appointment old : bookings.findByTrainerUserIdAndStatusInAndEndTimeAfter(trainerId,ACTIVE,now))
            require(!old.startTime.isBefore(end) || !old.endTime.isAfter(start),409,"TIME_TAKEN");

        for (Appointment old : bookings.findByAthleteUserIdOrderByStartTime(u.userId))
            require(!ACTIVE.contains(old.status) || !old.startTime.isBefore(end)
                || !old.endTime.isAfter(start),409,"ATHLETE_BUSY");

        Appointment b = new Appointment();
        b.athlete = u;
        b.trainer = t;
        b.startTime = start;
        b.endTime = end;
        b.status = "PENDING";
        b.createdAt = now;
        bookings.saveAndFlush(b);

        CalendarSync s = new CalendarSync();
        s.appointmentId = b.id;
        s.externalEventId = UUID.randomUUID().toString().replace("-","");
        s.desiredAction = "CREATE";
        s.status = "PENDING";
        s.updatedAt = now;
        syncs.saveAndFlush(s);
        return job(b,s);
    }

    private Appointment owned(long id) {
        long trainer = access.role("TRAINER");
        access.lock(Trainer.class,trainer);
        Appointment b = access.lock(Appointment.class,id);
        require(b.trainer.userId == trainer,403,"FORBIDDEN");
        return b;
    }
    public void notes(long id, String notes) {
        owned(id).trainerNotes = Rule.text(notes,5000);
    }
    ExternalCalendarPort.Job change(long id, String target) {
        boolean cancel = "CANCELLED".equals(target);
        Appointment b;
        Account caller = access.me();
        if (cancel && "USER".equals(caller.role)) {
            access.lock(Athlete.class,caller.id);
            b = access.lock(Appointment.class,id);
            require(caller.id.equals(b.athlete.userId),403,"FORBIDDEN");
        } else {
            b = owned(id);
        }
        if (cancel) require(b.startTime.isAfter(Instant.now()),409,"ALREADY_STARTED");
        boolean confirm = "CONFIRMED".equals(target) && b.status.equals("PENDING")
            && b.startTime.isAfter(Instant.now());
        boolean finish = "COMPLETED".equals(target) && b.status.equals("CONFIRMED")
            && !b.endTime.isAfter(Instant.now());
        require((cancel && ACTIVE.contains(b.status)) || confirm || finish,409,"INVALID_TRANSITION");
        b.status = target;
        if (!cancel) return null;
        CalendarSync s = access.lock(CalendarSync.class,id);
        s.desiredAction = "DELETE";
        s.status = "PENDING";
        s.updatedAt = Instant.now();
        return job(b,s);
    }

    private ExternalCalendarPort.Job job(Appointment b, CalendarSync s) {
        return new ExternalCalendarPort.Job(b.id,s.externalEventId,b.trainer.userId,b.startTime,b.endTime,s.desiredAction);
    }

    void mark(ExternalCalendarPort.Job job, ExternalCalendarPort.Result result) {
        CalendarSync s = access.lock(CalendarSync.class,job.appointmentId());
        // A late CREATE response must not overwrite a newer cancellation.
        s.status = s.desiredAction.equals(job.action()) ? result.name() : "UNKNOWN";
        s.updatedAt = Instant.now();
    }
}
