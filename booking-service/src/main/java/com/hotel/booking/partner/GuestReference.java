package com.hotel.booking.partner;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Pseudonymous guest reference (keyed HMAC of the e-mail) so logs can correlate a
 * guest's calls across partners without holding their personal data (GDPR Art. 4(5)/32).
 */
@Component
public class GuestReference {

    private final byte[] pepper;

    public GuestReference(PartnerProperties properties) {
        String value = properties.getGuestRefPepper();
        this.pepper = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
    }

    public String of(String email) {
        if (email == null || email.isBlank() || pepper.length == 0) {
            return "none";
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pepper, "HmacSHA256"));
            byte[] digest = mac.doFinal(email.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            return "g_" + HexFormat.of().formatHex(digest, 0, 8);
        } catch (Exception e) {
            return "none";
        }
    }
}
