# Booking partner connections (Expedia, Booking.com, ...)

Booking partners (OTAs such as Expedia, Booking.com, Agoda, Hotelbeds, or a channel manager acting
for them) connect to the hotel through `booking-service`, routed by the API gateway:

| Call | Endpoint |
| --- | --- |
| Check availability | `GET /api/partners/{partner}/availability?roomId=&checkIn=&checkOut=` |
| Create reservation | `POST /api/partners/{partner}/reservations` |
| Cancel reservation | `DELETE /api/partners/{partner}/reservations/{partnerReservationId}` |

Each partner has its own key (`PARTNER_KEY_<PARTNER>`), sent in `X-Partner-Key` and compared in
constant time. A blank key disables that partner. Reservations are idempotent on the partner's
own `partnerReservationId`, so partner retries never double-book. Partner bookings are stored in
the same `bookings` table with `channel` set to the partner, so availability is shared with
direct bookings.

## Scope: which partner API versions this targets

None yet. The endpoints above are the hotel's own vendor-neutral contract plus the per-partner
telemetry layer (`PartnerTelemetry`, `PartnerEvent`, outcome/fault classes). Real partners do not
call this JSON API directly; a partner adapter (in-house or a channel manager) translates their
protocol and records the same partner event for every call, in either direction:

| Partner | Current API to target in its adapter | Direction |
| --- | --- | --- |
| Booking.com | Connectivity APIs with token auth (basic auth sunset 31 Dec 2025); reservation payloads carry no guest phone since 28 Sep 2026 | Hotel pulls reservations, pushes availability and rates |
| Booking.com | Demand API v3.3 (v3.1 maintenance-only), only for search/demand use cases | Hotel calls Booking.com |
| Expedia | Lodging Supply GraphQL for reservations (legacy XML still live, no published sunset) | Expedia pushes via a connectivity provider, or hotel pulls |
| Expedia | Rapid v3, only for demand-side distribution | Hotel calls Expedia |

The logging rules below are protocol-independent: an adapter maps each pull, push or webhook to
`operation`, `outcome` and `fault` the same way, so Datadog queries do not change when adapters land.

## Was it us or them?

Every call, accepted or not, produces one partner event with an `outcome` and a `fault`:

| outcome | HTTP | fault | Meaning |
| --- | --- | --- | --- |
| `success`, `duplicate`, `cancelled`, `available` | 2xx | none | Healthy |
| `auth_failed` | 401 | partner | Wrong, missing or rotated key, or partner disabled |
| `unknown_partner` | 404 | partner | Partner name we have no contract with (tagged `partner:unknown`) |
| `schema_rejected` | 400 | partner | Unknown field, missing field or invalid dates (schema drift) |
| `card_data_rejected` | 400 | partner | Raw card number in the payload; rejected before parsing |
| `not_found` | 404 | partner | Cancel for a reservation we never received |
| `no_availability` | 409 | hotel | Partner sold inventory we no longer have (rate/availability sync gap) |
| `error` | 500 | hotel | Our failure |

## Datadog signals (us5)

Metrics (Micrometer Datadog registry, `DD_METRICS_ENABLED=true`), tagged
`service:booking-service`, `env`, `partner`, `operation`, `outcome`, `fault`:

| Metric | Use |
| --- | --- |
| `hotel.partner.requests` | Volume and error mix per partner |
| `hotel.partner.request.latency.avg` / `.max` | Our processing time per partner |
| `hotel.partner.booking.value.avg` | Booking value per partner and currency |
| `hotel.partner.booking.lead_time_days.avg` | Days between booking and check-in |
| `hotel.partner.booking.nights.avg` | Length of stay |

Example queries:

```
sum:hotel.partner.requests{env:demo} by {partner}.as_count()
sum:hotel.partner.requests{env:demo,fault:partner} by {partner,outcome}.as_count()
sum:hotel.partner.requests{env:demo,fault:hotel} by {partner,outcome}.as_count()
```

Logs (`DD_LOGS_ENABLED=true` ships them to the Datadog HTTP intake; otherwise an Agent tailing
stdout picks up the `partner.events` logger). Search: `service:booking-service @partner.partner:expedia`
or `service:booking-service partner_event outcome:schema_rejected`.

## Try it

```bash
cp .env.example .env          # fill in passwords and one key per partner (openssl rand -hex 16)
docker compose up -d --build  # add DD_API_KEY, DD_METRICS_ENABLED=true, DD_LOGS_ENABLED=true to ship to Datadog
set -a; . ./.env; set +a
python3 scripts/partner-traffic-simulator.py --base-url http://localhost:8080 --minutes 5
python3 scripts/partner-traffic-simulator.py --minutes 5 --anomaly expedia:schema   # inject a fault
```

Anomaly modes: `auth`, `schema`, `card_data`, `retry_storm`, `silence`, `overbook`
(see the script header).

## Logging for the threat model, within PCI DSS and GDPR

What each partner event logs (enough to investigate and to prove who caused a failure):

- When and who: timestamp, `request_id`, `partner`, source IP (`client_ip`), authentication result.
- What: `operation`, `partner_reservation_id`, `booking_id`, `room_id`, dates as `nights` and `lead_time_days`.
- Result: `outcome`, `fault`, `reason`, `http_status`, `latency_ms`.
- Business shape: `total_amount`, `currency`, so price or volume outliers per partner are visible.
- Guest: only `guest_ref`, a keyed HMAC of the e-mail (pseudonymous). It correlates one guest across
  partners without holding the e-mail, and cannot be reversed without `PARTNER_GUEST_REF_PEPPER`.
- Audit trail: partner bookings and cancellations also go to the audit service via Kafka with
  `performedBy=partner:<name>`.

What is never logged or stored:

- Card data (PCI DSS 3.3, 3.4, 10): payloads with a Luhn-valid card number are rejected before parsing
  and never written anywhere. Payment arrives only as a token (partner virtual card or PSP token),
  which is not logged either. This keeps the booking flow out of PCI cardholder-data scope.
- Guest name, e-mail, phone, address or request bodies (GDPR Art. 5(1)(c) data minimisation, Art. 32).
- Partner API keys or other secrets.

Operating rules:

- Retention: keep security and partner logs at least 12 months with 3 months searchable (PCI DSS 10.5.1);
  do not keep them longer than the dispute window needs (GDPR Art. 5(1)(e)).
- Access: restrict log indexes to the teams that operate partner connections; logs are read-only.
- Source IP is personal data under GDPR; it is kept for security under legitimate interest
  (Recital 49) and covered by the same retention.
- Metric tags stay low-cardinality and PII-free (no reservation ids, guest refs or IPs as tags).
- Unknown partner names are collapsed to `partner:unknown` so a caller cannot flood the tag space.
