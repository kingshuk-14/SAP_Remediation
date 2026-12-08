package com.s4cc.domain;

import com.fasterxml.jackson.annotation.JsonValue;

/** The eight application areas tracked by the command center. */
public enum ModuleCode {
    FI("FI", "Finance", "#4a9eff"),
    CO("CO", "Controlling", "#b18cff"),
    MM("MM", "Materials Management", "#46d5c8"),
    SD("SD", "Sales & Distribution", "#f2b544"),
    PP("PP", "Production Planning", "#ff8a5c"),
    WM("WM", "Warehouse Management", "#f472b6"),
    HR("HR", "Human Resources", "#8ee06a"),
    BASIS("BASIS", "Basis / Cross", "#8fa3b8");

    private final String code;
    private final String label;
    private final String color;

    ModuleCode(String code, String label, String color) {
        this.code = code;
        this.label = label;
        this.color = color;
    }

    @JsonValue
    public String getCode() { return code; }
    public String getLabel() { return label; }
    public String getColor() { return color; }

    /** Accepts codes, long names and free text; falls back to the object prefix, then BASIS. */
    public static ModuleCode parse(String value, String objectName) {
        if (value != null) {
            String v = value.trim().toUpperCase();
            for (ModuleCode m : values()) {
                if (m.code.equals(v) || m.label.toUpperCase().equals(v)) return m;
            }
            switch (v) {
                case "FINANCE": return FI;
                case "CONTROLLING": return CO;
                case "MATERIALS MANAGEMENT": return MM;
                case "SALES": case "SALES AND DISTRIBUTION": return SD;
                case "PRODUCTION": return PP;
                case "WAREHOUSE": return WM;
                case "HUMAN RESOURCES": case "HCM": return HR;
                case "BC": case "CROSS": case "ABAP": return BASIS;
                default: break;
            }
        }
        if (objectName != null) {
            String o = objectName.toUpperCase();
            if (o.startsWith("ZBASIS_") || o.startsWith("ZCC_") || o.startsWith("ZIF_")) return BASIS;
            if (o.length() > 3 && o.charAt(0) == 'Z') {
                String two = o.substring(1, 3);
                for (ModuleCode m : values()) {
                    if (m.code.equals(two)) return m;
                }
            }
        }
        return BASIS;
    }
}
