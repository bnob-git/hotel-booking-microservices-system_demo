package com.hotel.booking.partner;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Ships partner events to the Datadog HTTP logs intake in batches. Disabled unless
 * DD_LOGS_ENABLED=true and an API key is set; where a Datadog Agent already tails
 * container stdout, leave this off and rely on the partner.events log line instead.
 */
@Component
public class DatadogPartnerLogShipper {

    private static final Logger log = LoggerFactory.getLogger(DatadogPartnerLogShipper.class);
    private static final int MAX_QUEUE = 10_000;
    private static final int MAX_BATCH = 500;

    private final boolean enabled;
    private final String apiKey;
    private final String env;
    private final ObjectMapper objectMapper;
    private final RestClient client;
    private final BlockingQueue<PartnerEvent> queue = new LinkedBlockingQueue<>(MAX_QUEUE);

    public DatadogPartnerLogShipper(
            @Value("${datadog.logs.enabled:false}") boolean enabled,
            @Value("${datadog.api-key:}") String apiKey,
            @Value("${datadog.site:us5.datadoghq.com}") String site,
            @Value("${datadog.env:demo}") String env,
            ObjectMapper objectMapper) {
        this.enabled = enabled && apiKey != null && !apiKey.isBlank();
        this.apiKey = apiKey;
        this.env = env;
        this.objectMapper = objectMapper;
        this.client = RestClient.builder().baseUrl("https://http-intake.logs." + site).build();
    }

    public void enqueue(PartnerEvent event) {
        if (enabled && !queue.offer(event)) {
            log.warn("Datadog partner log queue full, dropping event {}", event.requestId());
        }
    }

    @Scheduled(fixedDelayString = "${datadog.logs.flush-ms:5000}")
    public void flush() {
        if (!enabled || queue.isEmpty()) {
            return;
        }
        List<PartnerEvent> batch = new ArrayList<>();
        queue.drainTo(batch, MAX_BATCH);
        List<Map<String, Object>> entries = batch.stream().map(this::toEntry).toList();
        try {
            client.post()
                    .uri("/api/v2/logs")
                    .header("DD-API-KEY", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(entries))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.warn("Failed to ship {} partner events to Datadog: {}", batch.size(), e.getMessage());
        }
    }

    private Map<String, Object> toEntry(PartnerEvent e) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("ddsource", "java");
        entry.put("service", "booking-service");
        entry.put("hostname", "booking-service");
        entry.put("status", "none".equals(e.fault()) ? "info" : "warn");
        entry.put("ddtags", "env:" + env + ",partner:" + e.partner() + ",operation:" + e.operation()
                + ",outcome:" + e.outcome() + ",fault:" + e.fault());
        entry.put("message", e.toLogLine());
        entry.put("partner", objectMapper.convertValue(e, Map.class));
        return entry;
    }
}
