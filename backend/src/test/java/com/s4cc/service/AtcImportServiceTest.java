package com.s4cc.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AtcImportServiceTest {

    @Test
    void resolvesRealAtcHeaders() {
        Map<String, Integer> cols = AtcImportService.mapColumns(List.of(
                "Object Name", "Object Type", "Package", "Check", "Message", "Priority", "Line", "SAP Note",
                "Simplification Item", "Quick Fix"));
        assertEquals(0, cols.get("object"));
        assertEquals("objectType", keyOfValue(cols, 1));
        assertEquals("pkg", keyOfValue(cols, 2));
        assertEquals("checkId", keyOfValue(cols, 3));
        assertEquals("checkText", keyOfValue(cols, 4));
        assertEquals("priority", keyOfValue(cols, 5));
        assertEquals("line", keyOfValue(cols, 6));
        assertEquals("noteNo", keyOfValue(cols, 7));
        assertEquals("ref", keyOfValue(cols, 8));
        assertEquals("quickFix", keyOfValue(cols, 9));
    }

    private static String keyOfValue(Map<String, Integer> cols, int idx) {
        return cols.entrySet().stream().filter(e -> e.getValue() == idx).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    @Test
    void keyIsStableAcrossWhitespaceAndCase() {
        String a = AtcImportService.keyOf("ZSD_PRICING_AUDIT", 42, "DB_OPERATION", "Direct read of KONV");
        String b = AtcImportService.keyOf(" zsd_pricing_audit ", 42, "db operation", "Direct  read of KONV");
        assertEquals(a, b);
    }

    @Test
    void keySeparatesLines() {
        String a = AtcImportService.keyOf("ZMM_A", 10, "CHK", "msg");
        String b = AtcImportService.keyOf("ZMM_A", 11, "CHK", "msg");
        assertNotEquals(a, b);
    }

    @Test
    void normalisesAtcPriorities() {
        assertEquals(1, AtcImportService.normalisePriority("Critical"));
        assertEquals(1, AtcImportService.normalisePriority("P1"));
        assertEquals(2, AtcImportService.normalisePriority("Warning"));
        assertEquals(2, AtcImportService.normalisePriority("Medium"));
        assertEquals(3, AtcImportService.normalisePriority("Information"));
    }

    @Test
    void onlyExplicitQuickFixFlagsCount() {
        assertTrue(AtcImportService.truthy("X"));
        assertTrue(AtcImportService.truthy("yes"));
        assertFalse(AtcImportService.truthy(""));
        assertFalse(AtcImportService.truthy("no"));
    }
}
