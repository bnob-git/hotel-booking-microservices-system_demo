#!/usr/bin/env python3
"""Simulate booking-partner traffic (Expedia, Booking.com, Agoda, Hotelbeds) against the
partner API so the per-partner signals show up in Datadog.

Normal traffic is a healthy mix of availability checks, bookings, retries and cancellations.
--anomaly injects one partner-side failure mode to try the "was it us or them?" signals:

  auth        partner rotated its key without telling us   -> outcome:auth_failed fault:partner
  schema      partner renamed a field (checkInDate -> arrivalDate) -> outcome:schema_rejected
  card_data   partner started sending raw card numbers     -> outcome:card_data_rejected
  retry_storm partner resends every booking 5x             -> outcome:duplicate
  silence     partner stops sending traffic                -> volume drops to zero
  overbook    partner books inventory we already sold      -> outcome:no_availability fault:hotel

Usage:
  PARTNER_KEY_EXPEDIA=... PARTNER_KEY_BOOKING_COM=... \\
  python3 scripts/partner-traffic-simulator.py --base-url http://localhost:8080 --minutes 5 \\
      --anomaly expedia:schema
Keys are read from the same PARTNER_KEY_<PARTNER> variables the booking-service uses.
Only synthetic guests (example.com) and test card numbers are ever sent.
"""
import argparse
import datetime as dt
import json
import os
import random
import time
import urllib.error
import urllib.request
import uuid

PARTNERS = {
    # partner: (requests per tick, share of bookings vs availability checks)
    "expedia": (6, 0.35),
    "booking_com": (8, 0.30),
    "agoda": (3, 0.30),
    "hotelbeds": (2, 0.40),
}
ROOM_IDS = list(range(1, 11))
TEST_PAN = "4111 1111 1111 1111"  # public Visa test number


def call(method, url, key, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if key is not None:
        req.add_header("X-Partner-Key", key)
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            return resp.status, json.loads(resp.read() or b"{}")
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read() or b"{}")
        except ValueError:
            return e.code, {}
    except urllib.error.URLError as e:
        return 0, {"error": str(e.reason)}


def reservation(partner):
    check_in = dt.date.today() + dt.timedelta(days=random.randint(1, 300))
    nights = random.choice([1, 1, 2, 2, 3, 4, 7])
    return {
        "partnerReservationId": f"{partner[:3].upper()}-{uuid.uuid4().hex[:10]}",
        "roomId": random.choice(ROOM_IDS),
        "checkInDate": check_in.isoformat(),
        "checkOutDate": (check_in + dt.timedelta(days=nights)).isoformat(),
        "guestName": "Synthetic Guest",
        "guestEmail": f"guest-{random.randint(1, 5000)}@example.com",
        "totalAmount": round(random.uniform(60, 350) * nights, 2),
        "currency": random.choice(["USD", "USD", "EUR", "GBP"]),
        "paymentToken": f"tok_{uuid.uuid4().hex[:16]}",
    }


def tick(base, partner, keys, anomaly, booked, stats):
    per_tick, booking_share = PARTNERS[partner]
    mode = anomaly.get(partner)
    if mode == "silence":
        return
    key = keys.get(partner)
    if mode == "auth":
        key = "rotated-" + uuid.uuid4().hex
    url = f"{base}/api/partners/{partner}"
    for _ in range(per_tick):
        roll = random.random()
        if roll < booking_share:
            body = reservation(partner)
            if mode == "schema":
                body["arrivalDate"] = body.pop("checkInDate")
            elif mode == "card_data":
                body["paymentToken"] = TEST_PAN
            elif mode == "overbook" and booked:
                prev = random.choice(booked)
                body.update(roomId=prev["roomId"], checkInDate=prev["checkInDate"],
                            checkOutDate=prev["checkOutDate"])
            repeats = 5 if mode == "retry_storm" else (2 if random.random() < 0.05 else 1)
            for _ in range(repeats):
                status, resp = call("POST", f"{url}/reservations", key, body)
                stats[(partner, resp.get("status", str(status)))] = stats.get((partner, resp.get("status", str(status))), 0) + 1
            if status == 201:
                booked.append({**body, "partner": partner})
        elif roll < 0.9:
            check_in = dt.date.today() + dt.timedelta(days=random.randint(1, 300))
            q = f"?roomId={random.choice(ROOM_IDS)}&checkIn={check_in}&checkOut={check_in + dt.timedelta(days=2)}"
            status, resp = call("GET", f"{url}/availability{q}", key)
            label = resp.get("status") or {True: "available", False: "unavailable"}.get(resp.get("available"), str(status))
            stats[(partner, label)] = stats.get((partner, label), 0) + 1
        else:
            mine = [b for b in booked if b["partner"] == partner]
            if mine:
                b = mine.pop(random.randrange(len(mine)))
                booked.remove(b)
                status, resp = call("DELETE", f"{url}/reservations/{b['partnerReservationId']}", key)
                stats[(partner, resp.get("status", str(status)))] = stats.get((partner, resp.get("status", str(status))), 0) + 1


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--base-url", default="http://localhost:8080")
    p.add_argument("--minutes", type=float, default=5)
    p.add_argument("--interval", type=float, default=2.0, help="seconds between ticks")
    p.add_argument("--anomaly", action="append", default=[], help="partner:mode, repeatable")
    args = p.parse_args()

    keys = {name: os.environ.get(f"PARTNER_KEY_{name.upper()}", "") for name in PARTNERS}
    anomaly = dict(a.split(":", 1) for a in args.anomaly)
    booked, stats = [], {}
    end = time.time() + args.minutes * 60
    while time.time() < end:
        for partner in PARTNERS:
            tick(args.base_url.rstrip("/"), partner, keys, anomaly, booked, stats)
        time.sleep(args.interval)
    for (partner, outcome), n in sorted(stats.items()):
        print(f"{partner:12} {outcome:20} {n}")


if __name__ == "__main__":
    main()
