-- Legacy booking_db as the PostgreSQL/JPA booking-service left it:
-- the schema Hibernate generated plus the starter data and ~10 months of stay history.
-- Loaded by the postgres container on first start (after init.sql creates the databases).

\connect booking_db

CREATE TABLE IF NOT EXISTS rooms (
    id        BIGSERIAL PRIMARY KEY,
    name      VARCHAR(255) NOT NULL UNIQUE,
    type      VARCHAR(255),
    price     NUMERIC(38, 2),
    available BOOLEAN NOT NULL
);

CREATE TABLE IF NOT EXISTS bookings (
    id             BIGSERIAL PRIMARY KEY,
    check_in_date  DATE   NOT NULL,
    check_out_date DATE   NOT NULL,
    room_id        BIGINT NOT NULL,
    user_id        BIGINT NOT NULL
);

INSERT INTO rooms (name, type, price, available)
VALUES ('Room 101', 'STANDARD', 60.00, true),
       ('Room 102', 'STANDARD', 65.00, true),
       ('Room 103', 'STANDARD', 70.00, true),
       ('Room 201', 'DELUXE', 120.00, true),
       ('Room 202', 'DELUXE', 130.00, true),
       ('Room 203', 'DELUXE', 140.00, true),
       ('Suite 301', 'SUITE', 200.00, true),
       ('Suite 302', 'SUITE', 220.00, true),
       ('Penthouse', 'SUITE', 350.00, false),
       ('Budget Room', 'STANDARD', 50.00, true);

INSERT INTO bookings (check_in_date, check_out_date, user_id, room_id)
VALUES ('2026-12-10', '2026-12-12', 1, 1),
       ('2026-12-15', '2026-12-18', 2, 2),
       ('2026-12-20', '2026-12-22', 3, 3),
       ('2026-12-28', '2027-01-02', 4, 7),
       ('2027-01-05', '2027-01-08', 5, 8),
       ('2027-01-15', '2027-01-18', 1, 4);

-- Past stays: one 2-4 night stay per room per week from January to October 2026.
INSERT INTO bookings (check_in_date, check_out_date, user_id, room_id)
SELECT DATE '2026-01-05' + (w * 7 + r % 3),
       DATE '2026-01-05' + (w * 7 + r % 3) + (2 + (w + r) % 3),
       1 + (w + r) % 5,
       r
FROM generate_series(1, 10) AS r,
     generate_series(0, 42) AS w;
