package com.hotel.booking.partner;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Inbound API for booking partners (OTAs such as Expedia and Booking.com, or a channel
 * manager acting for them). Each partner authenticates with its own key in X-Partner-Key.
 * Every call, accepted or not, produces one partner event (metrics + sanitised log).
 */
@RestController
@RequestMapping("/api/partners/{partner}")
public class PartnerController {

    private static final Logger log = LoggerFactory.getLogger(PartnerController.class);
    public static final String KEY_HEADER = "X-Partner-Key";

    private final PartnerAuthenticator authenticator;
    private final PartnerReservationService service;
    private final PartnerTelemetry telemetry;
    private final GuestReference guestReference;

    public PartnerController(PartnerAuthenticator authenticator,
                             PartnerReservationService service,
                             PartnerTelemetry telemetry,
                             GuestReference guestReference) {
        this.authenticator = authenticator;
        this.service = service;
        this.telemetry = telemetry;
        this.guestReference = guestReference;
    }

    @PostMapping("/reservations")
    public ResponseEntity<?> create(@PathVariable("partner") String rawPartner,
                                    @RequestHeader(value = KEY_HEADER, required = false) String key,
                                    @RequestBody(required = false) String body,
                                    HttpServletRequest http) {
        Call call = new Call(rawPartner, "create_reservation", http);
        PartnerReservationRequest req = null;
        try {
            authenticator.authenticate(call.partner, key);
            req = service.parse(body);
            PartnerReservationService.Result result = service.create(call.partner, req);
            call.finish(result.outcome(), "ok", req, result.booking().getId());
            return ResponseEntity.status(result.outcome().status()).body(new PartnerReservationResponse(
                    call.partner, req.partnerReservationId(), result.booking().getId(), req.roomId(),
                    req.checkInDate(), req.checkOutDate(), result.outcome().tag(), call.requestId));
        } catch (PartnerException e) {
            call.finish(e.getOutcome(), e.getReason(), req, null);
            return call.error(e.getOutcome(), e.getReason());
        } catch (Exception e) {
            log.error("Partner reservation failed request_id={}", call.requestId, e);
            call.finish(PartnerOutcome.ERROR, e.getClass().getSimpleName(), req, null);
            return call.error(PartnerOutcome.ERROR, "internal_error");
        }
    }

    @DeleteMapping("/reservations/{partnerReservationId}")
    public ResponseEntity<?> cancel(@PathVariable("partner") String rawPartner,
                                    @PathVariable String partnerReservationId,
                                    @RequestHeader(value = KEY_HEADER, required = false) String key,
                                    HttpServletRequest http) {
        Call call = new Call(rawPartner, "cancel_reservation", http);
        call.partnerReservationId = partnerReservationId;
        try {
            authenticator.authenticate(call.partner, key);
            var booking = service.cancel(call.partner, partnerReservationId);
            call.roomId = booking.getRoomId();
            call.finish(PartnerOutcome.CANCELLED, "ok", null, booking.getId());
            return ResponseEntity.ok(Map.of("partner", call.partner, "partnerReservationId", partnerReservationId,
                    "status", "cancelled", "requestId", call.requestId));
        } catch (PartnerException e) {
            call.finish(e.getOutcome(), e.getReason(), null, null);
            return call.error(e.getOutcome(), e.getReason());
        } catch (Exception e) {
            log.error("Partner cancellation failed request_id={}", call.requestId, e);
            call.finish(PartnerOutcome.ERROR, e.getClass().getSimpleName(), null, null);
            return call.error(PartnerOutcome.ERROR, "internal_error");
        }
    }

    @GetMapping("/availability")
    public ResponseEntity<?> availability(@PathVariable("partner") String rawPartner,
                                          @RequestHeader(value = KEY_HEADER, required = false) String key,
                                          @RequestParam Long roomId,
                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
                                          HttpServletRequest http) {
        Call call = new Call(rawPartner, "check_availability", http);
        call.roomId = roomId;
        try {
            authenticator.authenticate(call.partner, key);
            boolean available = service.isAvailable(roomId, checkIn, checkOut);
            call.finish(PartnerOutcome.AVAILABLE, available ? "available" : "unavailable", null, null);
            return ResponseEntity.ok(Map.of("partner", call.partner, "roomId", roomId,
                    "available", available, "requestId", call.requestId));
        } catch (PartnerException e) {
            call.finish(e.getOutcome(), e.getReason(), null, null);
            return call.error(e.getOutcome(), e.getReason());
        } catch (Exception e) {
            log.error("Partner availability failed request_id={}", call.requestId, e);
            call.finish(PartnerOutcome.ERROR, e.getClass().getSimpleName(), null, null);
            return call.error(PartnerOutcome.ERROR, "internal_error");
        }
    }

    /** Tracks one partner call from arrival to its single telemetry event. */
    private final class Call {
        final String partner;
        final String operation;
        final String requestId = UUID.randomUUID().toString();
        final String clientIp;
        final long startNanos = System.nanoTime();
        String partnerReservationId;
        Long roomId;

        Call(String rawPartner, String operation, HttpServletRequest http) {
            String normalised = authenticator.normalise(rawPartner);
            // Unknown partner names are collapsed to keep metric tag cardinality bounded.
            this.partner = authenticator.isKnown(normalised) ? normalised : "unknown";
            this.operation = operation;
            String forwarded = http.getHeader("X-Forwarded-For");
            this.clientIp = forwarded != null && !forwarded.isBlank()
                    ? forwarded.split(",")[0].trim() : http.getRemoteAddr();
        }

        void finish(PartnerOutcome outcome, String reason, PartnerReservationRequest req, Long bookingId) {
            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
            boolean success = outcome == PartnerOutcome.SUCCESS;
            telemetry.record(new PartnerEvent(
                    requestId, partner, operation, outcome.tag(), outcome.fault().name().toLowerCase(),
                    reason, outcome.status().value(), latencyMs, clientIp,
                    req != null ? req.partnerReservationId() : partnerReservationId,
                    bookingId,
                    req != null ? req.roomId() : roomId,
                    req != null ? guestReference.of(req.guestEmail()) : "none",
                    success ? PartnerReservationService.nights(req) : null,
                    success ? PartnerReservationService.leadTimeDays(req) : null,
                    success ? req.totalAmount() : null,
                    req != null ? req.currency() : null));
        }

        ResponseEntity<Map<String, Object>> error(PartnerOutcome outcome, String reason) {
            return ResponseEntity.status(outcome.status()).body(Map.of(
                    "partner", partner, "status", outcome.tag(), "reason", reason, "requestId", requestId));
        }
    }
}
