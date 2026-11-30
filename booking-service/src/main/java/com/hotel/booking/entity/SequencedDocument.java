package com.hotel.booking.entity;

/**
 * A document keyed by a numeric id drawn from the "counters" collection,
 * so the REST contract keeps the Long ids the legacy PostgreSQL identity columns produced.
 */
public interface SequencedDocument {

    Long getId();

    void setId(Long id);

    String sequenceName();
}
