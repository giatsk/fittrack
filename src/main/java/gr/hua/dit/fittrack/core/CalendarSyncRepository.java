package gr.hua.dit.fittrack.core;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
import java.time.Instant;

interface CalendarSyncRepository extends JpaRepository<CalendarSync, Long> {

}
