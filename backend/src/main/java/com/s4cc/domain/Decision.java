package com.s4cc.domain;

/** What the programme intends to do with a work item. Undecided is the only non-terminal state. */
public enum Decision {
    UNDECIDED("Undecided"),
    FIX("Fix in place"),
    RETIRE("Retire / decommission"),
    REPLACE("Replace with standard"),
    KEEP("Keep as-is");

    private final String label;

    Decision(String label) { this.label = label; }

    public String getLabel() { return label; }

    public static Decision parse(String value) {
        if (value == null || value.isBlank()) return UNDECIDED;
        String v = value.trim().toUpperCase();
        for (Decision d : values()) {
            if (d.name().equals(v) || d.label.toUpperCase().equals(v)) return d;
        }
        throw new IllegalArgumentException("Unknown decision: " + value
                + " (expected UNDECIDED, FIX, RETIRE, REPLACE or KEEP)");
    }
}
