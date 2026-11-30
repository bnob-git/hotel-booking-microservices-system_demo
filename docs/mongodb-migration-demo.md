# Demo: modernising the booking service from PostgreSQL to MongoDB

A 15-minute live walkthrough for a lunch and learn. The hotel platform starts with its
booking data in PostgreSQL (the legacy JPA schema), the booking service is moved to
MongoDB, the data is migrated and verified, and the app keeps working unchanged.

| Before | After |
| --- | --- |
| `bookings` rows hold only `room_id` / `user_id` | One document per booking with the room and guest embedded |
| Listing bookings = JOIN rooms + one User Service call per row | One read, no JOIN, no cross-service call |
| Revenue report = JOIN + GROUP BY | One `$group` on one collection |
| New attribute = `ALTER TABLE` + deploy | Add the field |
| Spring Data JPA + Hibernate | Spring Data MongoDB, same REST API and business rules |

What moved: rooms and bookings (booking service). Users and audit events stay in
PostgreSQL, so the demo also shows an incremental, one-service-at-a-time migration.

## Setup (before the session, ~5 minutes)

Requirements: Docker, Java 21.

```bash
cp .env.example .env            # set POSTGRES_PASSWORD, JWT_SECRET, AI_SERVICE_TOKEN
                                # add MONGO_PORT=27018 if something already listens on 27017
for s in user-service booking-service audit-service api-gateway; do (cd $s && ./mvnw -q package -DskipTests); done
docker compose down -v          # start from an empty PostgreSQL and MongoDB
docker compose up -d --build
docker compose --profile migration build migration
```

Wait until `docker compose ps` shows `hotel-postgres` and `hotel-mongo` healthy, then open
http://localhost:3000 and sign in as `admin` / `admin123` (local demo account).
Optional: connect MongoDB Compass to `mongodb://localhost:27017/?directConnection=true`
(use your `MONGO_PORT` instead of 27017 if you set it).

## Walkthrough

### 1. The legacy platform (2 min)

The booking data lives in PostgreSQL: 10 rooms and 436 bookings (the starter data plus ten
months of stays), loaded from `migration/legacy/booking-legacy-data.sql`.

```bash
docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d booking_db' < migration/legacy/demo-queries.sql
```

Talking points: a booking row is just ids; showing a booking needs a JOIN to `rooms` and a
call to the User Service for the guest name (see `BookingMapper`); the revenue report is a
JOIN + GROUP BY.

In the UI, open **Bookings**: the list is empty. The booking service already runs on MongoDB
and nothing has been migrated yet.

### 2. The new data model (3 min)

Show the code changes in the booking service:

- `entity/Booking.java`: `@Document` instead of `@Entity`; embeds `RoomSnapshot` and
  `GuestSnapshot` (extended reference pattern) and stores `nights` / `totalPrice`
  (computed pattern). Compound indexes for the availability check and "my bookings".
- `repository/BookingRepository.java`: the JPQL overlap query becomes a MongoDB query
  (`$gt` / `$lt`), same method names, so `BookingService` barely changes.
- `service/SequenceGeneratorService.java`: keeps numeric ids so URLs and clients do not change.
- `config/MongoConfig.java`: multi-document transactions keep `@Transactional` working.

### 3. Migrate (3 min)

```bash
docker compose run --rm migration plan     # what moves, and a sample document
docker compose run --rm migration run      # copy rooms and bookings, align id counters, build indexes
docker compose run --rm migration verify   # prove it
```

`verify` checks counts, field-by-field equality for every row, the availability query on
several date windows, and the revenue report, PostgreSQL against MongoDB. Expect
`ALL CHECKS PASSED`. `run` is safe to repeat until cutover (it overwrites by id).

### 4. Cut over: the app on MongoDB (3 min)

Refresh **Bookings** in the UI: the migrated bookings are back, same ids, rooms and guests.

- **Rooms → Room 202 → Book**, 3 nights: it is written by the MongoDB booking service and
  shows at the bottom of **Bookings**.
- Try to book the same room on an overlapping date: rejected with "Room already booked for
  these dates", the same business rule as before.

Show the new document (it gets the next id after the migrated ones):

```bash
docker compose exec mongo mongosh hotel --quiet --eval 'db.bookings.find().sort({_id: -1}).limit(1)'
```

Run `verify` again: the migrated data still matches and it reports one booking written since cutover.

### 5. What MongoDB gives us now (3 min)

```bash
docker compose exec -T mongo mongosh hotel --quiet --file /dev/stdin < migration/demo-queries.js
```

1. One booking is one document.
2. The availability check uses the `room_stay` index (IXSCAN, 1 document examined).
3. Revenue by room type with one `$group`; matches the SQL report plus the booking made
   after cutover (DELUXE is one booking / 3 nights / 390.00 higher for the Room 202 stay).
4. Top guests by spend without calling the User Service.
5. A new field on one booking with no schema migration.

## Reset

```bash
docker compose down -v && docker compose up -d
```

## Next steps to mention

- Move users and audit events the same way (the audit payload is already JSON).
- For a live system: dual-write or change data capture from PostgreSQL during cutover
  instead of a one-shot copy; Atlas for managed replica sets, Atlas Search for room search.

## Files

| Path | Purpose |
| --- | --- |
| `migration/migrate.py` | plan / run / verify migration tool |
| `migration/legacy/booking-legacy-data.sql` | legacy schema and data loaded into PostgreSQL |
| `migration/legacy/demo-queries.sql` | "before" queries |
| `migration/demo-queries.js` | "after" queries |
| `booking-service/` | the service, now on Spring Data MongoDB |
