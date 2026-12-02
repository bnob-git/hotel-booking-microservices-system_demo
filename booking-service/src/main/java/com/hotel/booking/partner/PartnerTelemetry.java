package com.hotel.booking.partner;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Emits per-partner metrics (exported to Datadog when enabled) and one structured log
 * line per partner call. Metric tags are low-cardinality: partner, operation, outcome, fault.
 */
@Component
public class PartnerTelemetry {

    public static final String REQUESTS = "hotel.partner.requests";
    public static final String LATENCY = "hotel.partner.request.latency";
    public static final String BOOKING_VALUE = "hotel.partner.booking.value";
    public static final String LEAD_TIME = "hotel.partner.booking.lead_time_days";
    public static final String NIGHTS = "hotel.partner.booking.nights";

    private static final Logger log = LoggerFactory.getLogger("partner.events");

    private final MeterRegistry registry;
    private final DatadogPartnerLogShipper shipper;

    public PartnerTelemetry(MeterRegistry registry, DatadogPartnerLogShipper shipper) {
        this.registry = registry;
        this.shipper = shipper;
    }

    public void record(PartnerEvent event) {
        String[] tags = {
                "partner", event.partner(),
                "operation", event.operation(),
                "outcome", event.outcome(),
                "fault", event.fault()
        };
        registry.counter(REQUESTS, tags).increment();
        Timer.builder(LATENCY).tags(tags).register(registry)
                .record(Duration.ofMillis(event.latencyMs()));

        if ("success".equals(event.outcome())) {
            if (event.totalAmount() != null) {
                DistributionSummary.builder(BOOKING_VALUE)
                        .tags("partner", event.partner(), "currency", String.valueOf(event.currency()))
                        .register(registry).record(event.totalAmount().doubleValue());
            }
            if (event.leadTimeDays() != null) {
                DistributionSummary.builder(LEAD_TIME).tags("partner", event.partner())
                        .register(registry).record(event.leadTimeDays());
            }
            if (event.nights() != null) {
                DistributionSummary.builder(NIGHTS).tags("partner", event.partner())
                        .register(registry).record(event.nights());
            }
        }

        if ("none".equals(event.fault())) {
            log.info(event.toLogLine());
        } else {
            log.warn(event.toLogLine());
        }
        shipper.enqueue(event);
    }
}
