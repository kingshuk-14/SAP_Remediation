package com.s4cc.domain;

/** Usage band derived from SCMON / SUSG execution counts. UNKNOWN means no usage import covered the object. */
public enum UsageBand {
    HOT("Hot", 500),
    WARM("Warm", 50),
    COLD("Cold", 1),
    UNUSED("Unused", 0),
    UNKNOWN("No data", -1);

    private final String label;
    private final long threshold;

    UsageBand(String label, long threshold) {
        this.label = label;
        this.threshold = threshold;
    }

    public String getLabel() { return label; }

    public static UsageBand of(Long calls) {
        if (calls == null) return UNKNOWN;
        if (calls >= HOT.threshold) return HOT;
        if (calls >= WARM.threshold) return WARM;
        if (calls >= COLD.threshold) return COLD;
        return UNUSED;
    }
}
