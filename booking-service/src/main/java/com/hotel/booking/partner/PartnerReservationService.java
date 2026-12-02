package com.hotel.booking.partner;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.booking.dto.AuditEventRequest;
import com.hotel.booking.dto.AuditEventType;
import com.hotel.booking.entity.Booking;
import com.hotel.booking.entity.Room;
import com.hotel.booking.kafka.AuditEventProducer;
import com.hotel.booking.repository.BookingRepository;
import com.hotel.booking.repository.RoomRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class PartnerReservationService {

    private static final Logger log = LoggerFactory.getLogger(PartnerReservationService.class);

    private final BookingRepository bookingRepository;
    private final RoomRepository roomRepository;
    private final AuditEventProducer auditEventProducer;
    private final ObjectMapper strictMapper;

    public PartnerReservationService(BookingRepository bookingRepository,
                                     RoomRepository roomRepository,
                                     AuditEventProducer auditEventProducer,
                                     ObjectMapper objectMapper) {
        this.bookingRepository = bookingRepository;
        this.roomRepository = roomRepository;
        this.auditEventProducer = auditEventProducer;
        this.strictMapper = objectMapper.copy()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /** Parses a raw partner payload, rejecting card data and unexpected fields (schema drift). */
    public PartnerReservationRequest parse(String rawBody) {
        if (CardDataGuard.containsPan(rawBody)) {
            throw new PartnerException(PartnerOutcome.CARD_DATA_REJECTED, "pan_in_payload");
        }
        PartnerReservationRequest req;
        try {
            req = strictMapper.readValue(rawBody, PartnerReservationRequest.class);
        } catch (Exception e) {
            throw new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "unparseable_or_unknown_field");
        }
        if (req.partnerReservationId() == null || req.partnerReservationId().isBlank()) {
            throw new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "missing_partner_reservation_id");
        }
        if (req.roomId() == null) {
            throw new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "missing_room_id");
        }
        validateDates(req.checkInDate(), req.checkOutDate());
        return req;
    }

    @Transactional
    public Result create(String partner, PartnerReservationRequest req) {
        Optional<Booking> existing = bookingRepository
                .findByChannelAndPartnerReservationId(partner, req.partnerReservationId());
        if (existing.isPresent()) {
            return new Result(existing.get(), PartnerOutcome.DUPLICATE);
        }

        Room room = roomRepository.findById(req.roomId())
                .orElseThrow(() -> new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "unknown_room"));
        if (!room.getAvailable()) {
            throw new PartnerException(PartnerOutcome.NO_AVAILABILITY, "room_closed");
        }
        if (bookingRepository.existsByRoomAndDateOverlap(req.roomId(), req.checkInDate(), req.checkOutDate())) {
            throw new PartnerException(PartnerOutcome.NO_AVAILABILITY, "overbooked");
        }

        Booking booking = new Booking(req.checkInDate(), req.checkOutDate(), req.roomId(), null);
        booking.setChannel(partner);
        booking.setPartnerReservationId(req.partnerReservationId());
        Booking saved = bookingRepository.save(booking);

        publishAudit(AuditEventType.BOOKING_CREATED, partner, saved, room, "Partner booking created");
        return new Result(saved, PartnerOutcome.SUCCESS);
    }

    @Transactional
    public Booking cancel(String partner, String partnerReservationId) {
        Booking booking = bookingRepository
                .findByChannelAndPartnerReservationId(partner, partnerReservationId)
                .orElseThrow(() -> new PartnerException(PartnerOutcome.NOT_FOUND, "unknown_reservation"));
        Room room = roomRepository.findById(booking.getRoomId()).orElse(null);
        bookingRepository.delete(booking);
        publishAudit(AuditEventType.BOOKING_CANCELLED, partner, booking, room, "Partner booking cancelled");
        return booking;
    }

    public boolean isAvailable(Long roomId, LocalDate checkIn, LocalDate checkOut) {
        validateDates(checkIn, checkOut);
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "unknown_room"));
        return room.getAvailable() && !bookingRepository.existsByRoomAndDateOverlap(roomId, checkIn, checkOut);
    }

    private void validateDates(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn == null || checkOut == null) {
            throw new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "missing_dates");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "checkout_not_after_checkin");
        }
        if (checkIn.isBefore(LocalDate.now())) {
            throw new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "checkin_in_past");
        }
        if (checkOut.isAfter(LocalDate.now().plusYears(1))) {
            throw new PartnerException(PartnerOutcome.SCHEMA_REJECTED, "beyond_booking_window");
        }
    }

    private void publishAudit(AuditEventType type, String partner, Booking booking, Room room, String message) {
        Map<String, Object> payload = Map.of(
                "channel", partner,
                "partnerReservationId", booking.getPartnerReservationId(),
                "roomName", room == null ? "unknown" : room.getName(),
                "checkInDate", booking.getCheckInDate(),
                "checkOutDate", booking.getCheckOutDate()
        );
        try {
            auditEventProducer.send(new AuditEventRequest(
                    UUID.randomUUID(), type, "booking-service", "partner:" + partner,
                    "BOOKING", booking.getId(), payload, message));
        } catch (Exception e) {
            log.error("Failed to send audit event for partner booking {}", booking.getId(), e);
        }
    }

    public static long nights(PartnerReservationRequest req) {
        return ChronoUnit.DAYS.between(req.checkInDate(), req.checkOutDate());
    }

    public static long leadTimeDays(PartnerReservationRequest req) {
        return ChronoUnit.DAYS.between(LocalDate.now(), req.checkInDate());
    }

    public record Result(Booking booking, PartnerOutcome outcome) {
    }
}
