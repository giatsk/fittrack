package gr.hua.dit.fittrack.core;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
import java.time.Instant;

interface TrainerRepository extends JpaRepository<Trainer, Long> {
    List<Trainer> findBySpecialtyContainingIgnoreCase(String specialty);
}
