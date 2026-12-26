package gr.hua.dit.fittrack.core;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "users")
public class Account {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;
    String email;
    String passwordHash;
    String firstName;
    String lastName;
    String role;
}
