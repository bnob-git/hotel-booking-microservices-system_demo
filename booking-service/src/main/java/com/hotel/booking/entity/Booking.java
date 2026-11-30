package com.hotel.booking.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

@Document(collection = "bookings")
@CompoundIndexes({
        @CompoundIndex(name = "room_stay", def = "{ 'roomId': 1, 'checkInDate': 1, 'checkOutDate': 1 }"),
        @CompoundIndex(name = "guest_stays", def = "{ 'userId': 1, 'checkInDate': -1 }")
})
public class Booking implements SequencedDocument {

    @Id
    private Long id;

    private LocalDate checkInDate;

    private LocalDate checkOutDate;

    // Reference to the room (rooms collection)
    private Long roomId;

    // Reference to User Service (still on PostgreSQL)
    private Long userId;

    private GuestSnapshot guest;

    private RoomSnapshot room;

    private Integer nights;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal totalPrice;

    private Instant createdAt;

    public Booking() {}

    public Booking(LocalDate checkInDate, LocalDate checkOutDate, Long roomId, Long userId) {
        this.checkInDate = checkInDate;
        this.checkOutDate = checkOutDate;
        this.roomId = roomId;
        this.userId = userId;
    }

    @Override
    public String sequenceName() {
        return "bookings";
    }

    /**
     * Copies the room into the booking and recomputes nights and total price
     * (computed pattern); call after the dates are set.
     */
    public void snapshotRoom(Room room) {
        this.roomId = room.getId();
        this.room = RoomSnapshot.of(room);
        this.nights = (int) ChronoUnit.DAYS.between(checkInDate, checkOutDate);
        this.totalPrice = room.getPrice() == null
                ? null
                : room.getPrice().multiply(BigDecimal.valueOf(nights));
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public GuestSnapshot getGuest() {
        return guest;
    }

    public void setGuest(GuestSnapshot guest) {
        this.guest = guest;
    }

    public RoomSnapshot getRoom() {
        return room;
    }

    public void setRoom(RoomSnapshot room) {
        this.room = room;
    }

    public Integer getNights() {
        return nights;
    }

    public BigDecimal getTotalPrice() {
        return totalPrice;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
