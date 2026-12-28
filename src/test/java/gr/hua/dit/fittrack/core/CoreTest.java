package gr.hua.dit.fittrack.core;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CoreTest {
    static final String SCHEMA = "ft_test_" + UUID.randomUUID().toString().replace("-","");
    static final ThreadLocal<Long> principal = new ThreadLocal<>();
    static class Fake implements ExternalCalendarPort {
        boolean offline, timeout, busy;
        public boolean isFree(long trainer, Instant start, Instant end) {
            if (offline) throw new IllegalStateException();
            return !busy;
        }
        public Result apply(Job job) {
            if (timeout) throw new IllegalStateException();
            return Result.SYNCED;
        }
    }
    @TestConfiguration
    static class Config {
        @Bean Actor actor() { return () -> principal.get(); }
        @Bean Fake calendar() { return new Fake(); }
    }
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.flyway.default-schema", () -> SCHEMA);
        r.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        r.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO "+SCHEMA+", public");
    }
    @Autowired JdbcTemplate db;
    @Autowired ProfileService profiles;
    @Autowired AppointmentService appointments;
    @Autowired AvailabilityService hours;
    @Autowired BookingFlow flow;
    @Autowired Fake noc;
    Instant start;
    long first, second, slot;

    @BeforeEach void seed() {
        assertEquals(SCHEMA,db.queryForObject("select current_schema()",String.class));
        db.execute("TRUNCATE "+SCHEMA+".users RESTART IDENTITY CASCADE");
        noc.offline = noc.timeout = noc.busy = false;
        start = Instant.now().truncatedTo(ChronoUnit.HOURS).plusSeconds(86400);
        for (long id : new long[]{101,102}) {
            db.update("INSERT INTO users(id,email,password_hash,first_name,last_name,role) VALUES(?,?,'disabled','T','Demo','TRAINER')",id,id+"@example.org");
            db.update("INSERT INTO trainer_profiles(user_id,specialty) VALUES(?,'Yoga')",id);
            principal.set(id);
            slot = hours.save(null,start,start.plusSeconds(36000));
        }
        first = profiles.registerAthlete("a@example.org","disabled","A","Demo");
        second = profiles.registerAthlete("b@example.org","disabled","B","Demo");
        principal.set(first);
    }
    @AfterAll void clean() {
        principal.remove();
        db.execute("DROP SCHEMA "+SCHEMA+" CASCADE");
    }
    void reject(int status, Runnable call) {
        assertEquals(status,assertThrows(Rule.class,call::run).status);
    }
    int count(String table) {
        return db.queryForObject("SELECT count(*) FROM "+SCHEMA+"."+table,Integer.class);
    }
    @Test void athleteCanCancelOnlyOwnBooking() {
        long id = flow.book(101,start).id();
        principal.set(second);
        reject(403, () -> flow.change(id,"CANCELLED"));
        principal.set(first);
        assertEquals("CANCELLED",flow.change(id,"CANCELLED").status());
        principal.set(second);
        assertEquals("PENDING",flow.book(101,start).status());
    }
    @Test void sameAthleteDifferentTrainersOverlap() {
        flow.book(101,start);
        reject(409, () -> flow.book(102,start.plusSeconds(1800)));
        flow.book(102,start.plusSeconds(3600));
    }
    @Test void pastAndOutside() {
        reject(400,()->flow.book(101,Instant.now().minusSeconds(1)));
        reject(409,()->flow.book(101,start.minusSeconds(1)));
        assertEquals(0,count("appointments"));
    }
    @Test void overlapAndAdjacent() {
        flow.book(101,start);
        reject(409,()->flow.book(101,start.plusSeconds(1800)));
        flow.book(101,start.plusSeconds(3600));
        assertEquals(start.plusSeconds(7200),hours.free(101).getFirst().start());
    }
    @Test void databaseBlocksOverlapEvenWithoutService() {
        flow.book(101,start);
        assertThrows(DataIntegrityViolationException.class,()->db.execute("""
            INSERT INTO appointments(athlete_id,trainer_id,start_time,end_time,status)
            SELECT athlete_id,trainer_id,start_time+interval '30 min',end_time+interval '30 min','PENDING'
            FROM appointments
            """));
        assertEquals(1,count("appointments"));
    }
    @Test void rollbackSecondWrite() {
        db.execute("ALTER TABLE calendar_sync ADD CONSTRAINT force_failure CHECK (status <> 'PENDING')");
        try {
            assertThrows(DataIntegrityViolationException.class,()->flow.book(101,start));
            assertEquals(0,count("appointments"));
            assertEquals(0,count("calendar_sync"));
        } finally {
            db.execute("ALTER TABLE calendar_sync DROP CONSTRAINT force_failure");
        }
    }
    @Test void ownerAndState() {
        long id = flow.book(101,start).id();
        principal.set(second);
        reject(403,()->appointments.one(id));
        reject(403,()->flow.change(id,"CONFIRMED"));
        principal.set(102L);
        reject(403,()->appointments.notes(id,"private"));
        principal.set(101L);
        flow.change(id,"CONFIRMED");
        reject(409,()->flow.change(id,"COMPLETED"));
        appointments.notes(id,"demo");
        profiles.createPlan(first,"Plan","Demo");
        flow.change(id,"CANCELLED");
        reject(409,()->flow.change(id,"CONFIRMED"));
        principal.set(first);
        assertEquals(1,profiles.plans().size());
        flow.book(101,start);
    }
    @Test void calendarFailureBeforeAndAfterCommit() {
        noc.offline = true;
        reject(503,()->flow.book(101,start));
        assertEquals(0,count("appointments"));
        noc.offline = false;
        noc.timeout = true;
        var view = flow.book(101,start);
        assertEquals("UNKNOWN",view.syncStatus());
        assertEquals("PENDING",view.status());
        principal.set(101L);
        assertEquals("CANCELLED",flow.change(view.id(),"CANCELLED").status());
        assertEquals("DELETE",db.queryForObject("select desired_action from calendar_sync",String.class));
    }
    @Test void availabilityRollback() {
        flow.book(102,start);
        principal.set(102L);
        reject(409,()->hours.delete(slot));
        assertEquals(1,hours.mine().size());
    }
    @Test void profilesAndProgress() {
        profiles.edit("A","Demo","bio","goal",null);
        assertEquals("goal",profiles.me().goals());
        profiles.recordProgress("Test");
        assertEquals(1,profiles.history().size());
        principal.set(second);
        assertTrue(profiles.history().isEmpty());
        assertEquals(2,profiles.search("yog").size());
    }
    @Test void unavailableCalendarSlot() {
        noc.busy = true;
        reject(409,()->flow.book(101,start));
        assertEquals(0,count("appointments"));
    }
    @Test void duplicateAccount() {
        reject(409,()->profiles.registerAthlete(" A@example.org ","disabled","A","B"));
        assertEquals(2,count("athlete_profiles"));
    }
    @Test void staleResponseDoesNotUndoCancellation() {
        var job = appointments.reserve(101,start);
        principal.set(101L);
        flow.change(job.appointmentId(),"CANCELLED");
        appointments.mark(job,ExternalCalendarPort.Result.SYNCED);
        assertEquals("UNKNOWN",appointments.one(job.appointmentId()).syncStatus());
        assertEquals("DELETE",db.queryForObject("select desired_action from calendar_sync",String.class));
    }
    @Test void completionAfterEnd() {
        long id = flow.book(101,start).id();
        principal.set(101L);
        flow.change(id,"CONFIRMED");
        db.update("UPDATE appointments SET start_time=now()-interval '2 hours',end_time=now()-interval '1 hour' WHERE id=?",id);
        assertEquals("COMPLETED",flow.change(id,"COMPLETED").status());
    }
    @Test void sameTrainerRace() throws Exception {
        race(first,101,second,101,start,1);
    }
    @Test void finalQuotaRace() throws Exception {
        flow.book(101,start);
        flow.book(101,start.plusSeconds(3600));
        race(first,101,first,102,start.plusSeconds(7200),3);
    }
    @Test void differentTrainers() {
        flow.book(101,start);
        principal.set(second);
        flow.book(102,start);
        assertEquals(2,count("appointments"));
    }
    void race(long a,long t,long b,long u,Instant at,int expected) throws Exception {
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var x = pool.submit(()->attempt(a,t,at,gate));
            var y = pool.submit(()->attempt(b,u,at,gate));
            int left = x.get(15,TimeUnit.SECONDS), right = y.get(15,TimeUnit.SECONDS);
            assertTrue((left==201 && right==409)||(right==201 && left==409));
            assertEquals(expected,count("appointments"));
            assertEquals(expected,count("calendar_sync"));
        }
    }
    int attempt(long user,long trainer,Instant at,CyclicBarrier gate) throws Exception {
        principal.set(user);
        try {
            gate.await(5,TimeUnit.SECONDS);
            flow.book(trainer,at);
            return 201; // expected controller mapping, no HTTP server in this test
        } catch (Rule ex) {
            return ex.status;
        } finally {
            principal.remove();
        }
    }
}
