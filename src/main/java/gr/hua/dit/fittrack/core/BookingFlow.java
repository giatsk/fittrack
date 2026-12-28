package gr.hua.dit.fittrack.core;

import java.time.Instant;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static gr.hua.dit.fittrack.core.Rule.require;

@Service
@Transactional(propagation = Propagation.NEVER)
public class BookingFlow {
    private final AppointmentService local;
    private final ObjectProvider<ExternalCalendarPort> calendar;

    BookingFlow(AppointmentService local, ObjectProvider<ExternalCalendarPort> calendar) {
        this.local = local;
        this.calendar = calendar;
    }

    public AppointmentService.View book(long trainerId, Instant start) {
        local.precheck(trainerId,start);
        ExternalCalendarPort port = calendar.getIfAvailable();
        require(port != null,503,"CALENDAR_UNAVAILABLE");
        boolean free;
        try {
            free = port.isFree(trainerId,start,start.plusSeconds(3600));
        } catch (RuntimeException ex) {
            throw new Rule(503,"CALENDAR_UNAVAILABLE");
        }
        require(free,409,"CALENDAR_BUSY");
        var job = local.reserve(trainerId,start);
        send(job);
        return local.one(job.appointmentId());
    }
    public AppointmentService.View change(long id, String status) {
        var job = local.change(id,status);
        if (job != null) send(job);
        return local.one(id);
    }
    private void send(ExternalCalendarPort.Job job) {
        ExternalCalendarPort.Result result;
        try {
            ExternalCalendarPort port = calendar.getIfAvailable();
            if (port == null) return;
            result = port.apply(job);
        } catch (RuntimeException ex) {
            result = ExternalCalendarPort.Result.UNKNOWN;
        }
        local.mark(job,result == null ? ExternalCalendarPort.Result.UNKNOWN : result);
    }
}
