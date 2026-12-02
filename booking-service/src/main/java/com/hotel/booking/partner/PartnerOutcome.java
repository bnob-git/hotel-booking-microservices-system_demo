package com.hotel.booking.partner;

import org.springframework.http.HttpStatus;

/**
 * Result of one partner call. {@code fault} answers "was it us or them?":
 * PARTNER for bad credentials or payloads, HOTEL for our errors and inventory
 * we offered but could not honour, NONE for success.
 */
public enum PartnerOutcome {
    SUCCESS(HttpStatus.CREATED, Fault.NONE),
    DUPLICATE(HttpStatus.OK, Fault.NONE),
    CANCELLED(HttpStatus.OK, Fault.NONE),
    AVAILABLE(HttpStatus.OK, Fault.NONE),
    AUTH_FAILED(HttpStatus.UNAUTHORIZED, Fault.PARTNER),
    UNKNOWN_PARTNER(HttpStatus.NOT_FOUND, Fault.PARTNER),
    SCHEMA_REJECTED(HttpStatus.BAD_REQUEST, Fault.PARTNER),
    CARD_DATA_REJECTED(HttpStatus.BAD_REQUEST, Fault.PARTNER),
    NOT_FOUND(HttpStatus.NOT_FOUND, Fault.PARTNER),
    NO_AVAILABILITY(HttpStatus.CONFLICT, Fault.HOTEL),
    ERROR(HttpStatus.INTERNAL_SERVER_ERROR, Fault.HOTEL);

    public enum Fault { NONE, PARTNER, HOTEL }

    private final HttpStatus status;
    private final Fault fault;

    PartnerOutcome(HttpStatus status, Fault fault) {
        this.status = status;
        this.fault = fault;
    }

    public HttpStatus status() {
        return status;
    }

    public Fault fault() {
        return fault;
    }

    public String tag() {
        return name().toLowerCase();
    }
}
