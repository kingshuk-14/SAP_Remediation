package com.s4cc.domain;

/** Evidence state of a work item. DONE requires evidence and is what a change board signs off on. */
public enum VerificationStatus {
    PENDING("Pending"),
    IN_PROGRESS("In progress"),
    DONE("Verified"),
    FAILED("Re-check failed"),
    NOT_REQUIRED("Not required");

    private final String label;

    VerificationStatus(String label) { this.label = label; }

    public String getLabel() { return label; }

    public static VerificationStatus parse(String value) {
        if (value == null || value.isBlank()) return PENDING;
        String v = value.trim().toUpperCase().replace(' ', '_');
        for (VerificationStatus s : values()) {
            if (s.name().equals(v)) return s;
        }
        throw new IllegalArgumentException("Unknown verification status: " + value
                + " (expected PENDING, IN_PROGRESS, DONE, FAILED or NOT_REQUIRED)");
    }
}
