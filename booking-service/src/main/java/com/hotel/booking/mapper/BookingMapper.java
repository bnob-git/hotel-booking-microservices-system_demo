package com.hotel.booking.mapper;

import com.hotel.booking.dto.BookingResponse;
import com.hotel.booking.entity.Booking;
import com.hotel.booking.service.RoomService;
import com.hotel.booking.service.UserLookupService;
import org.springframework.stereotype.Component;

@Component
public class BookingMapper {

    private final RoomService roomService;
    private final UserLookupService userLookupService;

    public BookingMapper(UserLookupService userLookupService, RoomService roomService) {
        this.userLookupService  = userLookupService;
        this.roomService = roomService;
    }

    /**
     * Uses the guest and room embedded in the booking document; only falls back to
     * the User Service / rooms collection for a booking stored without them.
     */
    public BookingResponse toResponse(Booking booking) {

        String username = booking.getGuest() != null
                ? booking.getGuest().getUsername()
                : userLookupService.getUserById(booking.getUserId()).getUsername();

        String roomName = booking.getRoom() != null
                ? booking.getRoom().getName()
                : roomService.getRoomById(booking.getRoomId()).getName();

        return BookingResponse.of(
                booking,
                username,
                roomName
        );
    }
}
