package gr.hua.dit.fittrack.core;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "calendar_sync")
public class CalendarSync {
    @Id
    Long appointmentId;
    String externalEventId;
    String desiredAction;
    String status;
    Instant updatedAt;
}
