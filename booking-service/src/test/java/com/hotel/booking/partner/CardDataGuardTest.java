package com.hotel.booking.partner;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardDataGuardTest {

    @Test
    void detectsLuhnValidPans() {
        assertTrue(CardDataGuard.containsPan("{\"card\":\"4111111111111111\"}"));
        assertTrue(CardDataGuard.containsPan("card 5500-0000-0000-0004 exp"));
    }

    @Test
    void ignoresIdsAndNonLuhnNumbers() {
        assertFalse(CardDataGuard.containsPan("{\"partnerReservationId\":\"EXP-123456\",\"roomId\":3}"));
        assertFalse(CardDataGuard.containsPan("4111111111111112"));
        assertFalse(CardDataGuard.containsPan("{\"checkInDate\":\"2026-12-10\",\"totalAmount\":180.00}"));
    }
}
