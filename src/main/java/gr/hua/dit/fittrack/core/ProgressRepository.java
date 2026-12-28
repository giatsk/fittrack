package gr.hua.dit.fittrack.core;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
import java.time.Instant;

interface ProgressRepository extends JpaRepository<Progress, Long> {
    List<Progress> findByAthleteUserIdOrderByRecordedAtDesc(long athleteId);
}
