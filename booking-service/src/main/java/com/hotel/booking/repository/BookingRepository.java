package com.hotel.booking.repository;

import com.hotel.booking.entity.Booking;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface BookingRepository extends MongoRepository<Booking, Long> {

    // ================= FIND =================

    // All bookings for a specific user
    List<Booking> findByUserId(Long userId);

    // Method for existence checks
    boolean existsByUserId(Long userId);


    // All bookings for a specific room
    List<Booking> findByRoomId(Long roomId);

    // Method for existence checks
    boolean existsByRoomId(Long roomId);

    // ================= CHECK OVERLAPS =================

    // Checking for any existing booking overlaps (for CREATE)
    @Query(value = """
      { 'roomId': ?0,
        'checkOutDate': { '$gt': ?1 },
        'checkInDate': { '$lt': ?2 } }
    """, exists = true)
    boolean existsByRoomAndDateOverlap(
            Long roomId,
            LocalDate checkInDate,
            LocalDate checkOutDate
    );

    // Checking for overlapping bookings excluding a specific booking (for UPDATE)
    @Query(value = """
      { 'roomId': ?0,
        '_id': { '$ne': ?3 },
        'checkOutDate': { '$gt': ?1 },
        'checkInDate': { '$lt': ?2 } }
    """, exists = true)
    boolean existsByRoomAndDateOverlapExcludingBooking(
            Long roomId,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            Long bookingId
    );
}
