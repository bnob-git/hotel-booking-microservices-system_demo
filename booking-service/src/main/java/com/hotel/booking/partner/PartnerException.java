package com.hotel.booking.partner;

public class PartnerException extends RuntimeException {

    private final PartnerOutcome outcome;
    private final String reason;

    public PartnerException(PartnerOutcome outcome, String reason) {
        super(reason);
        this.outcome = outcome;
        this.reason = reason;
    }

    public PartnerOutcome getOutcome() {
        return outcome;
    }

    public String getReason() {
        return reason;
    }
}
