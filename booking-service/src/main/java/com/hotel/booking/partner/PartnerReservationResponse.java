package com.hotel.booking.partner;

import java.time.LocalDate;

public record PartnerReservationResponse(
        String partner,
        String partnerReservationId,
        Long bookingId,
        Long roomId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        String status,
        String requestId
) {
}
