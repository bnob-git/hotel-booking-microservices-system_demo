package com.hotel.booking.repository;

import com.hotel.booking.entity.Booking;
import org.bson.Document;
import org.bson.types.Decimal128;
import com.hotel.booking.entity.GuestSnapshot;
import com.hotel.booking.entity.Room;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.math.BigDecimal;
import java.util.Date;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@MongoRepositoryTest
class BookingRepositoryTest {

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void cleanUp() {
        bookingRepository.deleteAll();
    }

    @Test
    void shouldStoreBookingAsSingleDocumentWithEmbeddedSnapshots() {
        Room room = new Room("Suite 301", "SUITE", new BigDecimal("200.00"), true);
        room.setId(7L);

        Booking booking = new Booking(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 2), null, 4L);
        booking.setGuest(new GuestSnapshot("charlie"));
        booking.snapshotRoom(room);
        Booking saved = bookingRepository.save(booking);

        Document raw = mongoTemplate.getCollection("bookings")
                .find(new Document("_id", saved.getId())).first();

        assertNotNull(raw);
        assertFalse(raw.containsKey("_class"));
        assertEquals(7L, raw.getLong("roomId"));
        assertEquals("charlie", raw.get("guest", Document.class).getString("username"));
        assertEquals("Suite 301", raw.get("room", Document.class).getString("name"));
        assertEquals(new Decimal128(new BigDecimal("1000.00")), raw.get("totalPrice"));
        assertEquals(5, raw.getInteger("nights"));
        // LocalDate is stored as a native BSON date at UTC midnight
        assertEquals(Date.from(java.time.Instant.parse("2026-12-28T00:00:00Z")), raw.getDate("checkInDate"));
    }

    @Test
    void shouldNotFlagBackToBackStaysAsOverlap() {
        Long roomId = 10L;
        bookingRepository.save(new Booking(LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 15), roomId, 1L));

        assertFalse(bookingRepository.existsByRoomAndDateOverlap(
                roomId, LocalDate.of(2026, 8, 15), LocalDate.of(2026, 8, 18)));
        assertFalse(bookingRepository.existsByRoomAndDateOverlap(
                roomId, LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 10)));
    }

    @Test
    void shouldFindBookingsByUserId() {
        // Arrange
        Long userId = 1L;

        Booking booking1 = new Booking(
                LocalDate.now().plusDays(1),
                LocalDate.now().plusDays(3),
                10L,
                userId
        );

        Booking booking2 = new Booking(
                LocalDate.now().plusDays(5),
                LocalDate.now().plusDays(7),
                11L,
                userId
        );

        bookingRepository.save(booking1);
        bookingRepository.save(booking2);

        // Act
        List<Booking> bookings =
                bookingRepository.findByUserId(userId);

        // Assert
        assertEquals(2, bookings.size());
        assertTrue(
                bookings.stream()
                        .allMatch(b -> b.getUserId().equals(userId))
        );
    }

    @Test
    void shouldDetectOverlappingBooking() {
        // Arrange
        Long roomId = 10L;

        bookingRepository.save(
                new Booking(
                        LocalDate.of(2026, 8, 10),
                        LocalDate.of(2026, 8, 15),
                        roomId,
                        1L
                )
        );

        // Act
        boolean exists = bookingRepository.existsByRoomAndDateOverlap(
                roomId,
                LocalDate.of(2026, 8, 12),
                LocalDate.of(2026, 8, 18)
        );

        // Assert
        assertTrue(exists);
    }

    @Test
    void shouldExcludeBookingWhenCheckingOverlap() {
        // Arrange
        Long roomId = 10L;

        Booking booking = bookingRepository.save(
                new Booking(
                        LocalDate.of(2026, 8, 10),
                        LocalDate.of(2026, 8, 15),
                        roomId,
                        1L
                )
        );

        // Act
        boolean exists =
                bookingRepository.existsByRoomAndDateOverlapExcludingBooking(
                        roomId,
                        LocalDate.of(2026, 8, 10),
                        LocalDate.of(2026, 8, 15),
                        booking.getId()
                );

        // Assert
        assertFalse(exists);
    }

}
