"""PostgreSQL -> MongoDB migration for the booking service.

Reads the legacy relational tables (booking_db.rooms, booking_db.bookings and the
usernames in userservice_db.users), reshapes each booking into one self-contained
document, writes it to MongoDB, and proves the result matches the source.

    python migrate.py plan     # what will move, and one sample document
    python migrate.py run      # copy (idempotent until cutover: re-running overwrites by id)
    python migrate.py verify   # row/document parity, business-query parity
    python migrate.py all      # run + verify (default)
"""

import argparse
import os
import sys
import time
from datetime import date, datetime, timezone
from decimal import Decimal

import psycopg
from bson.decimal128 import Decimal128
from bson.int64 import Int64
from pymongo import MongoClient, ReplaceOne

BATCH_SIZE = 500


# ---------------------------------------------------------------- transform

def to_bson_date(value: date) -> datetime:
    """SQL DATE -> BSON date at UTC midnight (how the Spring service stores LocalDate)."""
    return datetime(value.year, value.month, value.day, tzinfo=timezone.utc)


def to_decimal128(value):
    return None if value is None else Decimal128(Decimal(value))


def room_document(row: dict) -> dict:
    return {
        "_id": Int64(row["id"]),
        "name": row["name"],
        "type": row["type"],
        "price": to_decimal128(row["price"]),
        "available": row["available"],
    }


def booking_document(row: dict, room: dict | None, username: str | None) -> dict:
    """One booking row + its room row + the guest's username -> one document.

    Embeds a snapshot of the room (extended reference) and the guest, and stores the
    computed nights / totalPrice, so reading a booking needs no join or service call.
    """
    nights = (row["check_out_date"] - row["check_in_date"]).days
    doc = {
        "_id": Int64(row["id"]),
        "checkInDate": to_bson_date(row["check_in_date"]),
        "checkOutDate": to_bson_date(row["check_out_date"]),
        "roomId": Int64(row["room_id"]),
        "userId": Int64(row["user_id"]),
        "nights": nights,
    }
    if username is not None:
        doc["guest"] = {"username": username}
    if room is not None:
        doc["room"] = {
            "name": room["name"],
            "type": room["type"],
            "pricePerNight": to_decimal128(room["price"]),
        }
        if room["price"] is not None:
            doc["totalPrice"] = Decimal128(Decimal(room["price"]) * nights)
    return doc


# ---------------------------------------------------------------- source

def fetch_all(conn, sql, params=None) -> list[dict]:
    with conn.cursor(row_factory=psycopg.rows.dict_row) as cur:
        cur.execute(sql, params)
        return cur.fetchall()


def load_usernames(user_dsn: str) -> dict[int, str]:
    """Usernames live in the User Service database; missing it only drops the guest snapshot."""
    try:
        with psycopg.connect(user_dsn, connect_timeout=5) as conn:
            return {r["id"]: r["username"] for r in fetch_all(conn, "SELECT id, username FROM users")}
    except psycopg.Error as e:
        print(f"  ! users not readable ({e.__class__.__name__}); bookings migrate without guest snapshot")
        return {}


def read_source(args):
    with psycopg.connect(args.pg_booking) as conn:
        rooms = fetch_all(conn, "SELECT id, name, type, price, available FROM rooms ORDER BY id")
        bookings = fetch_all(conn, """
            SELECT id, check_in_date, check_out_date, room_id, user_id
            FROM bookings ORDER BY id""")
    return rooms, bookings, load_usernames(args.pg_users)


# ---------------------------------------------------------------- commands

def banner(title):
    print(f"\n=== {title} " + "=" * max(0, 60 - len(title)))


def cmd_plan(args, db):
    rooms, bookings, users = read_source(args)
    banner("PLAN: PostgreSQL -> MongoDB")
    print(f"  booking_db.rooms     {len(rooms):>6} rows  -> hotel.rooms")
    print(f"  booking_db.bookings  {len(bookings):>6} rows  -> hotel.bookings (room + guest embedded)")
    print(f"  userservice_db.users {len(users):>6} rows  -> guest.username snapshot (users stay in PostgreSQL)")
    if bookings:
        rooms_by_id = {r["id"]: r for r in rooms}
        sample = bookings[-1]
        print("\n  Sample: one SQL row + JOIN rooms + call to User Service becomes one document:")
        doc = booking_document(sample, rooms_by_id.get(sample["room_id"]), users.get(sample["user_id"]))
        for key, value in doc.items():
            print(f"    {key}: {value}")


def cmd_run(args, db):
    started = time.monotonic()
    rooms, bookings, users = read_source(args)
    rooms_by_id = {r["id"]: r for r in rooms}
    banner("RUN: copying data")

    def upsert(collection, docs):
        written = 0
        for i in range(0, len(docs), BATCH_SIZE):
            batch = docs[i:i + BATCH_SIZE]
            db[collection].bulk_write([ReplaceOne({"_id": d["_id"]}, d, upsert=True) for d in batch], ordered=False)
            written += len(batch)
        print(f"  {collection:<10} {written:>6} documents upserted")

    upsert("rooms", [room_document(r) for r in rooms])
    upsert("bookings", [
        booking_document(b, rooms_by_id.get(b["room_id"]), users.get(b["user_id"])) for b in bookings
    ])

    # Keep the numeric ids the API exposes: new rows continue after the highest migrated id.
    for name, rows in (("rooms", rooms), ("bookings", bookings)):
        if rows:
            db.counters.update_one({"_id": name}, {"$max": {"seq": Int64(max(r["id"] for r in rows))}}, upsert=True)
    print("  counters   rooms/bookings id sequences aligned")

    db.rooms.create_index("name", unique=True, name="name")
    db.bookings.create_index([("roomId", 1), ("checkInDate", 1), ("checkOutDate", 1)], name="room_stay")
    db.bookings.create_index([("userId", 1), ("checkInDate", -1)], name="guest_stays")
    print("  indexes    rooms.name (unique), bookings.room_stay, bookings.guest_stays")
    print(f"  done in {time.monotonic() - started:.2f}s")


OVERLAP_WINDOWS = [
    (1, date(2026, 12, 11), date(2026, 12, 14)),
    (7, date(2026, 12, 30), date(2027, 1, 1)),
    (4, date(2026, 3, 1), date(2026, 3, 31)),
    (2, date(2026, 12, 18), date(2026, 12, 20)),
]


def cmd_verify(args, db):
    banner("VERIFY: source vs target")
    rooms, bookings, users = read_source(args)
    rooms_by_id = {r["id"]: r for r in rooms}
    failures = 0

    def check(label, source, target):
        nonlocal failures
        ok = source == target
        failures += not ok
        print(f"  [{'PASS' if ok else 'FAIL'}] {label:<44} postgres={source}  mongodb={target}")

    # Scope every check to the migrated ids: documents the new service wrote after cutover are reported, not compared.
    booking_ids = [Int64(b["id"]) for b in bookings]
    migrated = {"_id": {"$in": booking_ids}}
    check("rooms count", len(rooms), db.rooms.count_documents({"_id": {"$in": [Int64(r["id"]) for r in rooms]}}))
    check("bookings count", len(bookings), db.bookings.count_documents(migrated))

    # Field-by-field parity for every migrated row.
    mismatched = 0
    target_rooms = {d["_id"]: d for d in db.rooms.find()}
    for r in rooms:
        if target_rooms.get(r["id"]) != room_document(r):
            mismatched += 1
    target_bookings = {d["_id"]: d for d in db.bookings.find(migrated)}
    for b in bookings:
        expected = booking_document(b, rooms_by_id.get(b["room_id"]), users.get(b["user_id"]))
        actual = target_bookings.get(b["id"])
        if actual is None or any(actual.get(k) != v for k, v in expected.items()):
            mismatched += 1
    check("rows with field differences", 0, mismatched)

    # The business query the service runs before every booking: room/date overlap.
    with psycopg.connect(args.pg_booking) as conn:
        for room_id, check_in, check_out in OVERLAP_WINDOWS:
            sql_count = fetch_all(conn, """
                SELECT COUNT(*) AS n FROM bookings
                WHERE room_id = %s AND check_out_date > %s AND check_in_date < %s""",
                                  (room_id, check_in, check_out))[0]["n"]
            mongo_count = db.bookings.count_documents({
                **migrated,
                "roomId": room_id,
                "checkOutDate": {"$gt": to_bson_date(check_in)},
                "checkInDate": {"$lt": to_bson_date(check_out)},
            })
            check(f"overlap room {room_id} {check_in}..{check_out}", sql_count, mongo_count)

        # Reporting: a JOIN + GROUP BY in SQL is a single-collection $group in MongoDB.
        sql_revenue = {
            r["type"]: Decimal(r["revenue"]) for r in fetch_all(conn, """
                SELECT r.type, SUM(r.price * (b.check_out_date - b.check_in_date)) AS revenue
                FROM bookings b JOIN rooms r ON r.id = b.room_id
                GROUP BY r.type""")
        }
    mongo_revenue = {
        d["_id"]: d["revenue"].to_decimal() for d in db.bookings.aggregate([
            {"$match": migrated},
            {"$group": {"_id": "$room.type", "revenue": {"$sum": "$totalPrice"}}}
        ])
    }
    def fmt(revenue):
        return ", ".join(f"{k} {v:,.2f}" for k, v in sorted(revenue.items()))

    check("revenue by room type", fmt(sql_revenue), fmt(mongo_revenue))

    written_since = db.bookings.count_documents({"_id": {"$nin": booking_ids}})
    if written_since:
        print(f"  [INFO] {written_since} booking(s) written by the MongoDB booking service since cutover")

    print(f"\n  {'ALL CHECKS PASSED' if failures == 0 else f'{failures} CHECK(S) FAILED'}")
    return failures


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", nargs="?", default="all", choices=["plan", "run", "verify", "all"])
    parser.add_argument("--pg-booking", default=os.getenv(
        "PG_BOOKING_DSN", "postgresql://postgres:postgres@localhost:5432/booking_db"))
    parser.add_argument("--pg-users", default=os.getenv(
        "PG_USERS_DSN", "postgresql://postgres:postgres@localhost:5432/userservice_db"))
    parser.add_argument("--mongo", default=os.getenv(
        "MONGODB_URI", "mongodb://localhost:27017/hotel?directConnection=true"))
    args = parser.parse_args(argv)

    client = MongoClient(args.mongo, tz_aware=True)
    db = client.get_default_database("hotel")

    if args.command == "plan":
        cmd_plan(args, db)
        return 0
    if args.command in ("run", "all"):
        cmd_run(args, db)
    if args.command in ("verify", "all"):
        return 1 if cmd_verify(args, db) else 0
    return 0


if __name__ == "__main__":
    sys.exit(main())
