package com.hotel.booking.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;

@Document(collection = "rooms")
public class Room implements SequencedDocument {

    @Id
    private Long id;

    @Indexed(unique = true)
    private String name;
    private String type;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal price;
    private boolean available;

    public Room() {}
    public Room(String name, String type, BigDecimal price, boolean available) {
        this.name = name;
        this.type = type;
        this.price = price;
        this.available = available;
    }

    @Override
    public String sequenceName() {
        return "rooms";
    }

    public Long getId() {
        return id;
    }
    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }
    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return type;
    }
    public void setType(String type) {
        this.type = type;
    }

    public BigDecimal getPrice() {
        return price;
    }
    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public boolean getAvailable() {
        return available;
    }
    public void setAvailable(boolean available) {
        this.available = available;
    }
}
