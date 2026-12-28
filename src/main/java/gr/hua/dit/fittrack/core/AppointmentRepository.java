package gr.hua.dit.fittrack.core;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
import java.time.Instant;

interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    List<Appointment> findByAthleteUserIdOrderByStartTime(long athleteId);
    List<Appointment> findByTrainerUserIdOrderByStartTime(long trainerId);

    long countByAthleteUserIdAndStatusInAndEndTimeAfter(
        long athleteId, Collection<String> states, Instant now);

    List<Appointment> findByTrainerUserIdAndStatusInAndEndTimeAfter(
        long trainerId, Collection<String> states, Instant now);

    boolean existsByTrainerUserIdAndAthleteUserIdAndStatusIn(
        long trainerId, long athleteId, Collection<String> states);
}
