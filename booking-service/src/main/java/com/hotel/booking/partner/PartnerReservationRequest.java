package com.hotel.booking.partner;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Normalised inbound reservation from a booking partner.
 * Payment arrives only as a partner/PSP token (e.g. a virtual card token): raw
 * card numbers are rejected before parsing and never reach this object.
 */
public record PartnerReservationRequest(
        String partnerReservationId,
        Long roomId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        String guestName,
        String guestEmail,
        BigDecimal totalAmount,
        String currency,
        String paymentToken
) {
}
