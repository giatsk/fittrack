package gr.hua.dit.fittrack.core;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "trainer_availability")
public class Availability {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "trainer_id")
    Trainer trainer;
    Instant startTime;
    Instant endTime;
}
