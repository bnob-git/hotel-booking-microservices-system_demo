package com.hotel.booking.repository;

import com.hotel.booking.TestcontainersConfiguration;
import com.hotel.booking.config.MongoConfig;
import com.hotel.booking.config.SequenceIdCallback;
import com.hotel.booking.service.SequenceGeneratorService;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Repository slice test against a real MongoDB (Testcontainers) with the service's mapping config.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ActiveProfiles("test")
@DataMongoTest
@Import({TestcontainersConfiguration.class, MongoConfig.class,
        SequenceIdCallback.class, SequenceGeneratorService.class})
public @interface MongoRepositoryTest {
}
