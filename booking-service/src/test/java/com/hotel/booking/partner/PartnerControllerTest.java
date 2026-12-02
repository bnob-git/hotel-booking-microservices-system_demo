package com.hotel.booking.partner;

import com.hotel.booking.entity.Room;
import com.hotel.booking.kafka.AuditEventProducer;
import com.hotel.booking.repository.BookingRepository;
import com.hotel.booking.repository.RoomRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PartnerControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private MeterRegistry meterRegistry;

    @MockBean
    private AuditEventProducer auditEventProducer;

    private Long roomId;

    @BeforeEach
    void setUp() {
        bookingRepository.deleteAll();
        roomRepository.deleteAll();
        roomId = roomRepository.save(new Room("Room 101", "STANDARD", new BigDecimal("60.00"), true)).getId();
    }

    private String body(String ref, int fromDays, int toDays) {
        return """
                {"partnerReservationId":"%s","roomId":%d,"checkInDate":"%s","checkOutDate":"%s",
                 "guestName":"Test Guest","guestEmail":"guest@example.com","totalAmount":180.00,
                 "currency":"USD","paymentToken":"tok_virtualcard_123"}
                """.formatted(ref, roomId, LocalDate.now().plusDays(fromDays), LocalDate.now().plusDays(toDays));
    }

    private double count(String partner, String outcome) {
        var c = meterRegistry.find(PartnerTelemetry.REQUESTS).tag("partner", partner).tag("outcome", outcome).counter();
        return c == null ? 0 : c.count();
    }

    @Test
    void createsPartnerBookingAndIsIdempotent() throws Exception {
        double before = count("expedia", "success");

        mockMvc.perform(post("/api/partners/expedia/reservations")
                        .header(PartnerController.KEY_HEADER, "test-expedia-key")
                        .contentType(APPLICATION_JSON).content(body("EXP-1", 5, 8)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.partner").value("expedia"));

        mockMvc.perform(post("/api/partners/expedia/reservations")
                        .header(PartnerController.KEY_HEADER, "test-expedia-key")
                        .contentType(APPLICATION_JSON).content(body("EXP-1", 5, 8)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("duplicate"));

        assertEquals(1, bookingRepository.count());
        assertEquals("expedia", bookingRepository.findAll().get(0).getChannel());
        assertEquals(before + 1, count("expedia", "success"));
        assertEquals(1, count("expedia", "duplicate"), 0.0001);
    }

    @Test
    void rejectsWrongKeyAsPartnerFault() throws Exception {
        mockMvc.perform(post("/api/partners/booking-com/reservations")
                        .header(PartnerController.KEY_HEADER, "wrong")
                        .contentType(APPLICATION_JSON).content(body("BKG-1", 5, 8)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.reason").value("invalid_key"));

        var counter = meterRegistry.find(PartnerTelemetry.REQUESTS)
                .tag("partner", "booking_com").tag("outcome", "auth_failed").tag("fault", "partner").counter();
        assertEquals(1, counter.count(), 0.0001);
    }

    @Test
    void disabledPartnerIsRejected() throws Exception {
        mockMvc.perform(post("/api/partners/agoda/reservations")
                        .header(PartnerController.KEY_HEADER, "")
                        .contentType(APPLICATION_JSON).content(body("AGD-1", 5, 8)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.reason").value("partner_disabled"));
    }

    @Test
    void unknownPartnerIsCollapsedToUnknownTag() throws Exception {
        mockMvc.perform(post("/api/partners/some-new-ota/reservations")
                        .header(PartnerController.KEY_HEADER, "x")
                        .contentType(APPLICATION_JSON).content(body("X-1", 5, 8)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.partner").value("unknown"));
    }

    @Test
    void rejectsCardNumbersWithoutStoringThem() throws Exception {
        String withPan = body("EXP-PAN", 5, 8).replace("tok_virtualcard_123", "4111 1111 1111 1111");

        mockMvc.perform(post("/api/partners/expedia/reservations")
                        .header(PartnerController.KEY_HEADER, "test-expedia-key")
                        .contentType(APPLICATION_JSON).content(withPan))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("card_data_rejected"));

        assertEquals(0, bookingRepository.count());
    }

    @Test
    void rejectsSchemaDrift() throws Exception {
        String drifted = body("EXP-2", 5, 8).replace("\"checkInDate\"", "\"arrivalDate\"");

        mockMvc.perform(post("/api/partners/expedia/reservations")
                        .header(PartnerController.KEY_HEADER, "test-expedia-key")
                        .contentType(APPLICATION_JSON).content(drifted))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("schema_rejected"));
    }

    @Test
    void overbookingIsHotelFault() throws Exception {
        mockMvc.perform(post("/api/partners/expedia/reservations")
                        .header(PartnerController.KEY_HEADER, "test-expedia-key")
                        .contentType(APPLICATION_JSON).content(body("EXP-3", 10, 12)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/partners/booking_com/reservations")
                        .header(PartnerController.KEY_HEADER, "test-booking-com-key")
                        .contentType(APPLICATION_JSON).content(body("BKG-3", 11, 13)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("overbooked"));

        var counter = meterRegistry.find(PartnerTelemetry.REQUESTS)
                .tag("partner", "booking_com").tag("outcome", "no_availability").tag("fault", "hotel").counter();
        assertEquals(1, counter.count(), 0.0001);
    }

    @Test
    void cancelsAndChecksAvailability() throws Exception {
        mockMvc.perform(post("/api/partners/expedia/reservations")
                        .header(PartnerController.KEY_HEADER, "test-expedia-key")
                        .contentType(APPLICATION_JSON).content(body("EXP-4", 20, 22)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/partners/expedia/availability")
                        .header(PartnerController.KEY_HEADER, "test-expedia-key")
                        .param("roomId", roomId.toString())
                        .param("checkIn", LocalDate.now().plusDays(20).toString())
                        .param("checkOut", LocalDate.now().plusDays(21).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));

        mockMvc.perform(delete("/api/partners/expedia/reservations/EXP-4")
                        .header(PartnerController.KEY_HEADER, "test-expedia-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"));

        assertEquals(0, bookingRepository.count());
    }
}
