package com.hotel.booking.repository;

import com.hotel.booking.entity.Room;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface RoomRepository extends MongoRepository<Room, Long> {

    Optional<Room> findByName(String name);

    long countByAvailableTrue(); // counts available rooms
}
