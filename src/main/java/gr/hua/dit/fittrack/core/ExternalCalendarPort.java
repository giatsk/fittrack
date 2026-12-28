package gr.hua.dit.fittrack.core;

import java.time.Instant;

/** Implement in the NOC adapter. Throw on network failure, never treat it as free. */
public interface ExternalCalendarPort {
    record Job(long appointmentId, String eventId, long trainerId, Instant start, Instant end, String action) {}
    enum Result { SYNCED, UNKNOWN, FAILED }
    boolean isFree(long trainerId, Instant start, Instant end);
    Result apply(Job job);
}
