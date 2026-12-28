package gr.hua.dit.fittrack.core;

import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static gr.hua.dit.fittrack.core.Rule.*;

@Service
@Transactional
public class ProfileService {
    private final Access access;
    private final AccountRepository accounts;
    private final AthleteRepository athletes;
    private final TrainerRepository trainers;
    private final ProgressRepository progress;
    private final TrainingPlanRepository plans;
    private final AppointmentRepository appointments;

    ProfileService(Access access, AccountRepository accounts, AthleteRepository athletes,
                   TrainerRepository trainers, ProgressRepository progress,
                   TrainingPlanRepository plans, AppointmentRepository appointments) {
        this.access = access;
        this.accounts = accounts;
        this.athletes = athletes;
        this.trainers = trainers;
        this.progress = progress;
        this.plans = plans;
        this.appointments = appointments;
    }

    public record Profile(long id, String firstName, String lastName, String role,
                          String bio, String goals, String specialty) {}
    public record Entry(long id, Instant recordedAt, String description) {}
    public record Plan(long id, long athleteId, long trainerId, String title, String content) {}
    // Internal authentication lookup only. Never return credentials through a controller.
    public record Login(long id, String role, String hash) {}

    public Optional<Login> loginData(String email) {
        return accounts.findByEmail(text(email,254).toLowerCase(Locale.ROOT))
            .map(a -> new Login(a.id, a.role, a.passwordHash));
    }

    /** Only the security service calls this method, after encoding the password. */
    public long registerAthlete(String email, String encodedPassword, String first, String last) {
        Account a = new Account();
        a.email = text(email,254).toLowerCase(Locale.ROOT);
        require(a.email.matches("^[^@\\s]+@[^@\\s]+$"),400,"INVALID_EMAIL");
        require(!accounts.findByEmail(a.email).isPresent(),409,"EMAIL_IN_USE");
        a.passwordHash = text(encodedPassword,255);
        a.firstName = text(first,100);
        a.lastName = text(last,100);
        a.role = "USER";
        accounts.saveAndFlush(a);
        Athlete profile = new Athlete();
        profile.userId = a.id;
        athletes.save(profile);
        return a.id;
    }

    private Profile trainerView(Trainer t) {
        Account a = access.get(Account.class,t.userId);
        return new Profile(a.id,a.firstName,a.lastName,a.role,t.bio,null,t.specialty);
    }
    public List<Profile> search(String specialty) {
        return trainers.findBySpecialtyContainingIgnoreCase(specialty == null ? "" : specialty.trim())
            .stream().map(this::trainerView).toList();
    }
    public Profile me() {
        Account a = access.me();
        if (a.role.equals("TRAINER")) return trainerView(access.get(Trainer.class,a.id));
        Athlete u = access.get(Athlete.class,a.id);
        return new Profile(a.id,a.firstName,a.lastName,a.role,u.bio,u.goals,null);
    }
    public Profile edit(String first, String last, String bio, String goals, String specialty) {
        Account a = access.me();
        a.firstName = text(first,100);
        a.lastName = text(last,100);
        if (a.role.equals("USER")) {
            Athlete u = access.get(Athlete.class,a.id);
            u.bio = bio;
            u.goals = goals;
        } else {
            Trainer t = access.get(Trainer.class,a.id);
            t.specialty = text(specialty,120);
            t.bio = bio;
        }
        return me();
    }
    public long recordProgress(String description) {
        Progress p = new Progress();
        p.athlete = access.get(Athlete.class,access.role("USER"));
        p.recordedAt = Instant.now();
        p.description = text(description,5000);
        return progress.save(p).id;
    }
    public List<Entry> history() {
        return progress.findByAthleteUserIdOrderByRecordedAtDesc(access.role("USER"))
            .stream().map(p -> new Entry(p.id,p.recordedAt,p.description)).toList();
    }
    public long createPlan(long athleteId, String title, String content) {
        long trainerId = access.role("TRAINER");
        require(appointments.existsByTrainerUserIdAndAthleteUserIdAndStatusIn(
            trainerId,athleteId,List.of("CONFIRMED","COMPLETED")),403,"NO_TRAINING_RELATION");
        TrainingPlan p = new TrainingPlan();
        p.trainer = access.get(Trainer.class,trainerId);
        p.athlete = access.get(Athlete.class,athleteId);
        p.title = text(title,150);
        p.content = text(content,10000);
        return plans.save(p).id;
    }
    public List<Plan> plans() {
        Account a = access.me();
        var rows = a.role.equals("USER") ? plans.findByAthleteUserId(a.id) : plans.findByTrainerUserId(a.id);
        return rows.stream().map(p -> new Plan(p.id,p.athlete.userId,p.trainer.userId,p.title,p.content)).toList();
    }
}
