BEGIN;

DO $$
DECLARE
athlete1 bigint;
    athlete2 bigint;
    trainer1 bigint;
    trainer2 bigint;
    session_start timestamptz :=
        CURRENT_DATE + INTERVAL '2 days 10 hours';
BEGIN

INSERT INTO users
(email,password_hash,first_name,last_name,role)
VALUES ('test1@example.com','TEST','Test','One','USER')
    RETURNING id INTO athlete1;

INSERT INTO users
(email,password_hash,first_name,last_name,role)
VALUES ('test2@example.com','TEST','Test','Two','USER')
    RETURNING id INTO athlete2;

INSERT INTO users
(email,password_hash,first_name,last_name,role)
VALUES ('trainer1@example.com','TEST','Trainer','One','TRAINER')
    RETURNING id INTO trainer1;

INSERT INTO users
(email,password_hash,first_name,last_name,role)
VALUES ('trainer2@example.com','TEST','Trainer','Two','TRAINER')
    RETURNING id INTO trainer2;

INSERT INTO athlete_profiles(user_id)
VALUES (athlete1),(athlete2);

INSERT INTO trainer_profiles(user_id,specialty)
VALUES (trainer1,'Fitness'),(trainer2,'Yoga');

-- TEST 1: Duplicate email
BEGIN
INSERT INTO users
(email,password_hash,first_name,last_name,role)
VALUES ('test1@example.com','TEST','A','B','USER');

RAISE EXCEPTION 'TEST 1 FAILED';
EXCEPTION WHEN unique_violation THEN
        RAISE NOTICE 'TEST 1 PASSED - Duplicate email rejected';
END;

    -- TEST 2: Invalid role
BEGIN
INSERT INTO users
(email,password_hash,first_name,last_name,role)
VALUES ('invalid@example.com','TEST','A','B','ADMIN');

RAISE EXCEPTION 'TEST 2 FAILED';
EXCEPTION WHEN check_violation THEN
        RAISE NOTICE 'TEST 2 PASSED - Invalid role rejected';
END;

    -- TEST 3: Uppercase email
BEGIN
INSERT INTO users
(email,password_hash,first_name,last_name,role)
VALUES ('TEST@example.com','TEST','A','B','USER');

RAISE EXCEPTION 'TEST 3 FAILED';
EXCEPTION WHEN check_violation THEN
        RAISE NOTICE 'TEST 3 PASSED - Invalid email rejected';
END;

    -- TEST 4: Foreign key
BEGIN
INSERT INTO athlete_profiles(user_id)
VALUES (-99999);

RAISE EXCEPTION 'TEST 4 FAILED';
EXCEPTION WHEN foreign_key_violation THEN
        RAISE NOTICE 'TEST 4 PASSED - Foreign key protected';
END;

    -- TEST 5: Duplicate profile
BEGIN
INSERT INTO athlete_profiles(user_id)
VALUES (athlete1);

RAISE EXCEPTION 'TEST 5 FAILED';
EXCEPTION WHEN unique_violation THEN
        RAISE NOTICE 'TEST 5 PASSED - Duplicate profile rejected';
END;

    -- TEST 6: Invalid availability
BEGIN
INSERT INTO trainer_availability
(trainer_id,start_time,end_time)
VALUES (trainer1,session_start,
        session_start - INTERVAL '1 hour');

RAISE EXCEPTION 'TEST 6 FAILED';
EXCEPTION WHEN check_violation THEN
        RAISE NOTICE 'TEST 6 PASSED - Invalid availability rejected';
END;

    -- TEST 7: Invalid duration
BEGIN
INSERT INTO appointments
(athlete_id,trainer_id,start_time,end_time,status)
VALUES (athlete1,trainer1,session_start,
        session_start + INTERVAL '2 hours','PENDING');

RAISE EXCEPTION 'TEST 7 FAILED';
EXCEPTION WHEN check_violation THEN
        RAISE NOTICE 'TEST 7 PASSED - Invalid duration rejected';
END;

    -- Δημιουργία έγκυρης κράτησης ως προς τη βάση
INSERT INTO appointments
(athlete_id,trainer_id,start_time,end_time,status)
VALUES (athlete1,trainer1,session_start,
        session_start + INTERVAL '1 hour','CONFIRMED');

-- TEST 8: Trainer double booking
BEGIN
INSERT INTO appointments
(athlete_id,trainer_id,start_time,end_time,status)
VALUES (athlete2,trainer1,session_start,
        session_start + INTERVAL '1 hour','PENDING');

RAISE EXCEPTION 'TEST 8 FAILED';
EXCEPTION WHEN exclusion_violation THEN
        RAISE NOTICE 'TEST 8 PASSED - Trainer overlap rejected';
END;

    -- TEST 9: Athlete double booking
BEGIN
INSERT INTO appointments
(athlete_id,trainer_id,start_time,end_time,status)
VALUES (athlete1,trainer2,session_start,
        session_start + INTERVAL '1 hour','PENDING');

RAISE EXCEPTION 'TEST 9 FAILED';
EXCEPTION WHEN exclusion_violation THEN
        RAISE NOTICE 'TEST 9 PASSED - Athlete overlap rejected';
END;

    -- TEST 10: Partial overlap
BEGIN
INSERT INTO appointments
(athlete_id,trainer_id,start_time,end_time,status)
VALUES (athlete2,trainer1,
        session_start + INTERVAL '30 minutes',
        session_start + INTERVAL '90 minutes',
        'PENDING');

RAISE EXCEPTION 'TEST 10 FAILED';
EXCEPTION WHEN exclusion_violation THEN
        RAISE NOTICE 'TEST 10 PASSED - Partial overlap rejected';
END;

    -- TEST 11: Adjacent appointments
INSERT INTO appointments
(athlete_id,trainer_id,start_time,end_time,status)
VALUES (athlete2,trainer1,
        session_start + INTERVAL '1 hour',
        session_start + INTERVAL '2 hours',
        'PENDING');

RAISE NOTICE 'TEST 11 PASSED - Adjacent appointments allowed';

    -- TEST 12: Cancelled appointment frees slot
UPDATE appointments
SET status='CANCELLED'
WHERE athlete_id=athlete1;

INSERT INTO appointments
(athlete_id,trainer_id,start_time,end_time,status)
VALUES (athlete2,trainer1,session_start,
        session_start + INTERVAL '1 hour','PENDING');

RAISE NOTICE 'TEST 12 PASSED - Cancelled slot reusable';

    -- TEST 13: Empty progress description
BEGIN
INSERT INTO progress_entries
(athlete_id,recorded_at,description)
VALUES (athlete1,NOW(),'   ');

RAISE EXCEPTION 'TEST 13 FAILED';
EXCEPTION WHEN check_violation THEN
        RAISE NOTICE 'TEST 13 PASSED - Empty description rejected';
END;

    -- TEST 14: Invalid appointment status
BEGIN
INSERT INTO appointments
(athlete_id,trainer_id,start_time,end_time,status)
VALUES (athlete1,trainer2,session_start,
        session_start + INTERVAL '1 hour','INVALID');

RAISE EXCEPTION 'TEST 14 FAILED';
EXCEPTION WHEN check_violation THEN
        RAISE NOTICE 'TEST 14 PASSED - Invalid status rejected';
END;

    RAISE NOTICE 'ALL 14 DATABASE TESTS PASSED';

END $$;

ROLLBACK;