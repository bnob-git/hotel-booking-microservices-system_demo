package com.hotel.booking.partner;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

@Component
public class PartnerAuthenticator {

    private final PartnerProperties properties;

    public PartnerAuthenticator(PartnerProperties properties) {
        this.properties = properties;
    }

    public String normalise(String partner) {
        return partner == null ? "" : partner.trim().toLowerCase(Locale.ROOT).replace('-', '_');
    }

    public boolean isKnown(String partner) {
        return properties.getApiKeys().containsKey(partner);
    }

    public void authenticate(String partner, String presentedKey) {
        if (!isKnown(partner)) {
            throw new PartnerException(PartnerOutcome.UNKNOWN_PARTNER, "unknown_partner");
        }
        String expected = properties.getApiKeys().get(partner);
        if (expected == null || expected.isBlank()) {
            throw new PartnerException(PartnerOutcome.AUTH_FAILED, "partner_disabled");
        }
        if (presentedKey == null || presentedKey.isBlank()) {
            throw new PartnerException(PartnerOutcome.AUTH_FAILED, "missing_key");
        }
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                presentedKey.getBytes(StandardCharsets.UTF_8))) {
            throw new PartnerException(PartnerOutcome.AUTH_FAILED, "invalid_key");
        }
    }
}
