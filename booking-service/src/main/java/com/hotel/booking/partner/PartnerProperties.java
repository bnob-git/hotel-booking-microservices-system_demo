package com.hotel.booking.partner;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-partner credentials for inbound OTA / channel-manager connections.
 * A partner with a blank key is disabled: every request from it is rejected.
 */
@ConfigurationProperties(prefix = "partners")
public class PartnerProperties {

    private Map<String, String> apiKeys = new HashMap<>();

    /** Secret used to turn guest e-mails into a non-reversible reference for logs. */
    private String guestRefPepper = "";

    public Map<String, String> getApiKeys() {
        return apiKeys;
    }

    public void setApiKeys(Map<String, String> apiKeys) {
        this.apiKeys = apiKeys;
    }

    public String getGuestRefPepper() {
        return guestRefPepper;
    }

    public void setGuestRefPepper(String guestRefPepper) {
        this.guestRefPepper = guestRefPepper;
    }
}
