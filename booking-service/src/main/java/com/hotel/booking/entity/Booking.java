package com.hotel.booking.entity;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "bookings", uniqueConstraints = @UniqueConstraint(columnNames = {"channel", "partnerReservationId"}))
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private LocalDate checkInDate;

    @Column(nullable = false)
    private LocalDate checkOutDate;

    // Reference to Room Service (NOT entity relationship)
    @Column(nullable = false)
    private Long roomId;

    // Reference to User Service (NOT entity relationship); null for partner bookings
    private Long userId;

    // DIRECT for guests booking on our site, otherwise the partner (e.g. expedia, booking_com)
    @Column(length = 32)
    private String channel;

    // The partner's own reservation id, used for idempotency and cancellations
    @Column(length = 64)
    private String partnerReservationId;

    public Booking() {}

    public Booking(LocalDate checkInDate, LocalDate checkOutDate, Long roomId, Long userId) {
        this.checkInDate = checkInDate;
        this.checkOutDate = checkOutDate;
        this.roomId = roomId;
        this.userId = userId;
    }

    public Long getId() {
        return id;
    }

    public LocalDate getCheckInDate() {
        return checkInDate;
    }

    public void setCheckInDate(LocalDate checkInDate) {
        this.checkInDate = checkInDate;
    }

    public LocalDate getCheckOutDate() {
        return checkOutDate;
    }

    public void setCheckOutDate(LocalDate checkOutDate) {
        this.checkOutDate = checkOutDate;
    }

    public Long getRoomId() {
        return roomId;
    }

    public void setRoomId(Long roomId) {
        this.roomId = roomId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getChannel() {
        return channel == null ? "DIRECT" : channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public String getPartnerReservationId() {
        return partnerReservationId;
    }

    public void setPartnerReservationId(String partnerReservationId) {
        this.partnerReservationId = partnerReservationId;
    }

    public void setId(Long id) {
        this.id = id;
    }
}

