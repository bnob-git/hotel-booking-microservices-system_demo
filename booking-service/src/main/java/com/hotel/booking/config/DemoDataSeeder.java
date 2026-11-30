package com.hotel.booking.config;

import com.hotel.booking.entity.Booking;
import com.hotel.booking.entity.Room;
import com.hotel.booking.repository.BookingRepository;
import com.hotel.booking.repository.RoomRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Seeds the starter rooms and bookings (formerly data.sql) into an empty database.
 * Skipped when the collections already hold data, e.g. after running the PostgreSQL migration.
 */
@Component
@ConditionalOnProperty(name = "app.seed-demo-data", havingValue = "true", matchIfMissing = true)
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final RoomRepository roomRepository;
    private final BookingRepository bookingRepository;

    public DemoDataSeeder(RoomRepository roomRepository, BookingRepository bookingRepository) {
        this.roomRepository = roomRepository;
        this.bookingRepository = bookingRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (roomRepository.count() > 0) {
            log.info("Rooms already present, skipping demo data seed");
            return;
        }

        Map<String, Room> rooms = roomRepository.saveAll(List.of(
                new Room("Room 101", "STANDARD", new BigDecimal("60.00"), true),
                new Room("Room 102", "STANDARD", new BigDecimal("65.00"), true),
                new Room("Room 103", "STANDARD", new BigDecimal("70.00"), true),
                new Room("Room 201", "DELUXE", new BigDecimal("120.00"), true),
                new Room("Room 202", "DELUXE", new BigDecimal("130.00"), true),
                new Room("Room 203", "DELUXE", new BigDecimal("140.00"), true),
                new Room("Suite 301", "SUITE", new BigDecimal("200.00"), true),
                new Room("Suite 302", "SUITE", new BigDecimal("220.00"), true),
                new Room("Penthouse", "SUITE", new BigDecimal("350.00"), false),
                new Room("Budget Room", "STANDARD", new BigDecimal("50.00"), true)
        )).stream().collect(Collectors.toMap(Room::getName, Function.identity()));

        bookingRepository.saveAll(List.of(
                booking("2026-12-10", "2026-12-12", 1L, rooms.get("Room 101")),
                booking("2026-12-15", "2026-12-18", 2L, rooms.get("Room 102")),
                booking("2026-12-20", "2026-12-22", 3L, rooms.get("Room 103")),
                booking("2026-12-28", "2027-01-02", 4L, rooms.get("Suite 301")),
                booking("2027-01-05", "2027-01-08", 5L, rooms.get("Suite 302")),
                booking("2027-01-15", "2027-01-18", 1L, rooms.get("Room 201"))
        ));

        log.info("Seeded {} rooms and demo bookings", rooms.size());
    }

    private static Booking booking(String checkIn, String checkOut, Long userId, Room room) {
        Booking booking = new Booking(LocalDate.parse(checkIn), LocalDate.parse(checkOut), room.getId(), userId);
        booking.snapshotRoom(room);
        return booking;
    }
}
