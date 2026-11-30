-- The "before" side of the demo, against the legacy PostgreSQL booking_db:
--   docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d booking_db' < migration/legacy/demo-queries.sql

\echo '=== 1. A booking row only holds ids: the room needs a JOIN, the guest name needs a call to the User Service'
SELECT b.id, b.check_in_date, b.check_out_date, b.user_id, r.name AS room, r.type, r.price
FROM bookings b
JOIN rooms r ON r.id = b.room_id
WHERE b.id = 4;

\echo '=== 2. Availability check the service runs before every booking'
SELECT COUNT(*) AS overlapping_bookings
FROM bookings
WHERE room_id = 7 AND check_out_date > DATE '2026-12-30' AND check_in_date < DATE '2027-01-01';

\echo '=== 3. Reporting: revenue and nights by room type'
SELECT r.type,
       COUNT(*) AS bookings,
       SUM(b.check_out_date - b.check_in_date) AS nights,
       SUM(r.price * (b.check_out_date - b.check_in_date)) AS revenue
FROM bookings b
JOIN rooms r ON r.id = b.room_id
GROUP BY r.type
ORDER BY revenue DESC;
