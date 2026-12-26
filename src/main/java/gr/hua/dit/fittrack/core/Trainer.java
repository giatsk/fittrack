package gr.hua.dit.fittrack.core;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "trainer_profiles")
public class Trainer {
    @Id
    Long userId;
    String specialty;
    String bio;
}
