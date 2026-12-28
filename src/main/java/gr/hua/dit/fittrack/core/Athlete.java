package gr.hua.dit.fittrack.core;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "athlete_profiles")
public class Athlete {
    @Id
    Long userId;
    String goals;
    String bio;
}
