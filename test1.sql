BEGIN;

-- TEST 1: Δημιουργία χρηστών
INSERT INTO users
(email, password_hash, first_name, last_name, role)
VALUES
    ('avgoustis@example.com','TEST_ONLY','Avgoustis','Vitzilaios','USER'),
    ('maria@example.com','TEST_ONLY','Maria','Nikolaou','USER'),
    ('nikos@example.com','TEST_ONLY','Nikos','Papadopoulos','TRAINER'),
    ('eleni@example.com','TEST_ONLY','Eleni','Georgiou','TRAINER');

-- TEST 2: Δημιουργία προφίλ αθλητών
INSERT INTO athlete_profiles (user_id, goals, bio)
SELECT id, 'Muscle gain', 'Beginner'
FROM users WHERE email = 'avgoustis@example.com';

INSERT INTO athlete_profiles (user_id, goals, bio)
SELECT id, 'Weight loss', 'Intermediate'
FROM users WHERE email = 'maria@example.com';

-- TEST 3: Δημιουργία προφίλ trainers
INSERT INTO trainer_profiles (user_id, specialty, bio)
SELECT id, 'Personal Training', '5 years experience'
FROM users WHERE email = 'nikos@example.com';

INSERT INTO trainer_profiles (user_id, specialty, bio)
SELECT id, 'Yoga', 'Certified instructor'
FROM users WHERE email = 'eleni@example.com';

-- TEST 4: JOIN αθλητών
SELECT u.first_name, u.last_name, a.goals, a.bio
FROM users u
         JOIN athlete_profiles a ON u.id = a.user_id;

-- TEST 5: JOIN trainers
SELECT u.first_name, u.last_name, t.specialty, t.bio
FROM users u
         JOIN trainer_profiles t ON u.id = t.user_id;

-- TEST 6: Διαθεσιμότητα trainer
INSERT INTO trainer_availability
(trainer_id, start_time, end_time)
SELECT id,
       CURRENT_DATE + INTERVAL '1 day 10 hours',
    CURRENT_DATE + INTERVAL '1 day 18 hours'
FROM users WHERE email = 'nikos@example.com';

-- TEST 7: Δημιουργία κράτησης
INSERT INTO appointments
(athlete_id, trainer_id, start_time, end_time, status)
VALUES (
           (SELECT id FROM users WHERE email='avgoustis@example.com'),
           (SELECT id FROM users WHERE email='nikos@example.com'),
           CURRENT_DATE + INTERVAL '1 day 10 hours',
           CURRENT_DATE + INTERVAL '1 day 11 hours',
           'PENDING'
       );

-- TEST 8: Αποθήκευση συγχρονισμού
INSERT INTO calendar_sync
(appointment_id, external_event_id, desired_action, status)
SELECT id, 'test-event-001', 'CREATE', 'PENDING'
FROM appointments
WHERE athlete_id = (
    SELECT id FROM users WHERE email='avgoustis@example.com'
);

-- TEST 9: Αποδοχή κράτησης
UPDATE appointments
SET status = 'CONFIRMED',
    trainer_notes = 'First training session'
WHERE athlete_id = (
    SELECT id FROM users WHERE email='avgoustis@example.com'
);

-- TEST 10: Ενημέρωση συγχρονισμού
UPDATE calendar_sync
SET status = 'SYNCED',
    updated_at = NOW()
WHERE external_event_id = 'test-event-001';

-- TEST 11: Καταγραφή προόδου
INSERT INTO progress_entries
(athlete_id, recorded_at, description)
SELECT id, NOW(), 'Bench press 60kg - 10 reps'
FROM users WHERE email='avgoustis@example.com';

-- TEST 12: Δημιουργία πλάνου προπόνησης
INSERT INTO training_plans
(athlete_id, trainer_id, title, content)
VALUES (
           (SELECT id FROM users WHERE email='avgoustis@example.com'),
           (SELECT id FROM users WHERE email='nikos@example.com'),
           'Full Body Workout',
           'Squats 3x10, Bench Press 3x10, Pull Ups 3x8'
       );

-- TEST 13: Εμφάνιση κράτησης με πολλαπλά JOIN
SELECT
    ap.id,
    a.first_name AS athlete,
    t.first_name AS trainer,
    ap.start_time,
    ap.end_time,
    ap.status,
    cs.status AS sync_status
FROM appointments ap
         JOIN users a ON ap.athlete_id = a.id
         JOIN users t ON ap.trainer_id = t.id
         JOIN calendar_sync cs ON ap.id = cs.appointment_id;

-- TEST 14: Εμφάνιση προόδου
SELECT u.first_name, p.recorded_at, p.description
FROM progress_entries p
         JOIN users u ON p.athlete_id = u.id;

-- TEST 15: Εμφάνιση προγράμματος
SELECT
    a.first_name AS athlete,
    t.first_name AS trainer,
    p.title,
    p.content
FROM training_plans p
         JOIN users a ON p.athlete_id = a.id
         JOIN users t ON p.trainer_id = t.id;

-- TEST 16: Πλήθος εγγραφών ανά πίνακα
SELECT 'users' AS table_name, COUNT(*) FROM users
UNION ALL
SELECT 'athlete_profiles', COUNT(*) FROM athlete_profiles
UNION ALL
SELECT 'trainer_profiles', COUNT(*) FROM trainer_profiles
UNION ALL
SELECT 'trainer_availability', COUNT(*) FROM trainer_availability
UNION ALL
SELECT 'appointments', COUNT(*) FROM appointments
UNION ALL
SELECT 'calendar_sync', COUNT(*) FROM calendar_sync
UNION ALL
SELECT 'progress_entries', COUNT(*) FROM progress_entries
UNION ALL
SELECT 'training_plans', COUNT(*) FROM training_plans;

-- TEST 17: Ακύρωση κράτησης
UPDATE appointments
SET status = 'CANCELLED'
WHERE athlete_id = (
    SELECT id FROM users WHERE email='avgoustis@example.com'
);

UPDATE calendar_sync
SET desired_action = 'DELETE',
    status = 'PENDING'
WHERE external_event_id = 'test-event-001';

SELECT id, status FROM appointments;

-- TEST 18: Αναίρεση όλων των αλλαγών
ROLLBACK;

SELECT COUNT(*) AS remaining_users FROM users;