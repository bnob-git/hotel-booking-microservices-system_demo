package com.hotel.booking.partner;

import java.math.BigDecimal;

/**
 * One partner call as written to logs. Holds only the fields the threat model needs:
 * no guest name, e-mail, payment token, API key or request body.
 */
public record PartnerEvent(
        String requestId,
        String partner,
        String operation,
        String outcome,
        String fault,
        String reason,
        int httpStatus,
        long latencyMs,
        String clientIp,
        String partnerReservationId,
        Long bookingId,
        Long roomId,
        String guestRef,
        Long nights,
        Long leadTimeDays,
        BigDecimal totalAmount,
        String currency
) {

    public String toLogLine() {
        return "partner_event request_id=" + requestId
                + " partner=" + partner
                + " operation=" + operation
                + " outcome=" + outcome
                + " fault=" + fault
                + " reason=" + reason
                + " http_status=" + httpStatus
                + " latency_ms=" + latencyMs
                + " client_ip=" + clientIp
                + " partner_reservation_id=" + partnerReservationId
                + " booking_id=" + bookingId
                + " room_id=" + roomId
                + " guest_ref=" + guestRef
                + " nights=" + nights
                + " lead_time_days=" + leadTimeDays
                + " total_amount=" + totalAmount
                + " currency=" + currency;
    }
}
