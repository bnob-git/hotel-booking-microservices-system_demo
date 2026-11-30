package com.hotel.booking.entity;

import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;

/**
 * The room as it was when booked (extended reference pattern):
 * reads never need a second query to show the room name or the price paid.
 */
public class RoomSnapshot {

    private String name;
    private String type;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal pricePerNight;

    public RoomSnapshot() {}

    public RoomSnapshot(String name, String type, BigDecimal pricePerNight) {
        this.name = name;
        this.type = type;
        this.pricePerNight = pricePerNight;
    }

    public static RoomSnapshot of(Room room) {
        return new RoomSnapshot(room.getName(), room.getType(), room.getPrice());
    }

    public String getName() {
        return name;
    }

    public String getType() {
        return type;
    }

    public BigDecimal getPricePerNight() {
        return pricePerNight;
    }
}
