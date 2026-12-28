package gr.hua.dit.fittrack.core;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
import static gr.hua.dit.fittrack.core.Rule.require;

@Service
@Transactional
public class AvailabilityService {
    static final List<String> ACTIVE = List.of("PENDING","CONFIRMED");
    private final Access access;
    private final AvailabilityRepository hours;
    private final AppointmentRepository bookings;

    AvailabilityService(Access access, AvailabilityRepository hours, AppointmentRepository bookings) {
        this.access = access;
        this.hours = hours;
        this.bookings = bookings;
    }

    public record Window(long id, Instant start, Instant end) {
        boolean covers(Instant from, Instant to) {
            return !start.isAfter(from) && !end.isBefore(to);
        }
    }

    List<Window> windows(long trainer) {
        return hours.findByTrainerUserIdOrderByStartTime(trainer).stream()
            .map(h -> new Window(h.id,h.startTime,h.endTime)).toList();
    }

    public List<Window> mine() {
        return windows(access.role("TRAINER"));
    }

    // Subtract occupied intervals. A free interval may support several possible starts.
    public List<Window> free(long trainer) {
        access.role("USER");
        access.get(Trainer.class,trainer);
        Instant now = Instant.now();
        var busy = bookings.findByTrainerUserIdAndStatusInAndEndTimeAfter(trainer,ACTIVE,now);
        busy.sort(Comparator.comparing(b -> b.startTime));
        List<Window> result = new ArrayList<>();
        for (Window w : windows(trainer)) {
            Instant cursor = w.start.isBefore(now) ? now : w.start;
            for (Appointment b : busy) {
                if (!b.startTime.isBefore(w.end)) break;
                if (!b.endTime.isAfter(cursor)) continue;
                if (!cursor.plusSeconds(3600).isAfter(b.startTime))
                    result.add(new Window(w.id,cursor,b.startTime));
                cursor = b.endTime;
            }
            if (!cursor.plusSeconds(3600).isAfter(w.end))
                result.add(new Window(w.id,cursor,w.end));
        }
        return result;
    }

    public long save(Long id, Instant start, Instant end) {
        require(start != null && end != null && start.isBefore(end),400,"INVALID_WINDOW");
        Trainer t = access.lock(Trainer.class,access.role("TRAINER"));
        Availability h = id == null ? new Availability() : owned(id,t.userId);
        for (Window w : windows(t.userId))
            require(Objects.equals(id,w.id) || !start.isBefore(w.end) || !end.isAfter(w.start),
                    409,"OVERLAPPING_WINDOWS");
        h.trainer = t;
        h.startTime = start;
        h.endTime = end;
        hours.saveAndFlush(h);
        checkCoverage(t.userId);
        return h.id;
    }

    public void delete(long id) {
        long trainer = access.role("TRAINER");
        access.lock(Trainer.class,trainer);
        hours.delete(owned(id,trainer));
        hours.flush();
        checkCoverage(trainer);
    }

    private Availability owned(long id, long trainer) {
        Availability h = access.get(Availability.class,id);
        require(h.trainer.userId == trainer,403,"FORBIDDEN");
        return h;
    }

    private void checkCoverage(long trainer) {
        var periods = windows(trainer);
        for (Appointment b : bookings.findByTrainerUserIdAndStatusInAndEndTimeAfter(trainer,ACTIVE,Instant.now()))
            require(periods.stream().anyMatch(w -> w.covers(b.startTime,b.endTime)),409,"UNCOVERED_BOOKING");
    }
}
