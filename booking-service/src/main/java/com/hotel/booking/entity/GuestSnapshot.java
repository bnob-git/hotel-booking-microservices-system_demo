package com.hotel.booking.entity;

/**
 * The guest as known when the booking was made, copied from the User Service
 * so listing bookings no longer calls that service once per row.
 */
public class GuestSnapshot {

    private String username;

    public GuestSnapshot() {}

    public GuestSnapshot(String username) {
        this.username = username;
    }

    public String getUsername() {
        return username;
    }
}
