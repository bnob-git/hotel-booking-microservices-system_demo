package com.hotel.booking.mapper;

import com.hotel.booking.dto.BookingResponse;
import com.hotel.booking.dto.UserResponse;
import com.hotel.booking.entity.Booking;
import com.hotel.booking.entity.GuestSnapshot;
import com.hotel.booking.entity.Room;
import com.hotel.booking.service.RoomService;
import com.hotel.booking.service.UserLookupService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BookingMapperTest {

    @Mock
    private UserLookupService userLookupService;

    @Mock
    private RoomService roomService;

    @InjectMocks
    private BookingMapper bookingMapper;

    @Test
    void shouldUseEmbeddedSnapshotsWithoutCallingOtherServices() {
        Room room = new Room("Room 201", "DELUXE", new BigDecimal("120.00"), true);
        room.setId(4L);
        Booking booking = new Booking(LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 18), null, 1L);
        booking.setId(6L);
        booking.setGuest(new GuestSnapshot("demo"));
        booking.snapshotRoom(room);

        BookingResponse response = bookingMapper.toResponse(booking);

        assertEquals("demo", response.getUsername());
        assertEquals("Room 201", response.getRoomName());
        assertEquals(4L, response.getRoomId());
        verifyNoInteractions(userLookupService, roomService);
    }

    @Test
    void shouldFallBackToLookupsWhenSnapshotsAreMissing() {
        Room room = new Room("Room 101", "STANDARD", new BigDecimal("60.00"), true);
        room.setId(1L);
        Booking booking = new Booking(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12), 1L, 2L);
        UserResponse user = mock(UserResponse.class);
        when(user.getUsername()).thenReturn("alice");
        when(userLookupService.getUserById(2L)).thenReturn(user);
        when(roomService.getRoomById(1L)).thenReturn(room);

        BookingResponse response = bookingMapper.toResponse(booking);

        assertEquals("alice", response.getUsername());
        assertEquals("Room 101", response.getRoomName());
    }
}
