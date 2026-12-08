package com.s4cc.service;

import com.s4cc.dto.ApiDtos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RemediationServiceTest {

    private final RemediationService service = new RemediationService(null, null);

    @Test
    void rewritesKonvToPrcdElements() {
        var result = service.applyRules("SELECT kbetr FROM konv INTO TABLE lt_cond.");
        assertTrue(result.code().contains("prcd_elements"));
        assertFalse(result.code().toLowerCase().contains("from konv"));
        assertTrue(result.notes().stream().anyMatch(n -> n.getReference().contains("2267308")));
    }

    @Test
    void rewritesMaterialLengthAssumption() {
        var result = service.applyRules("DATA lv_matnr TYPE c LENGTH 18.");
        assertTrue(result.code().contains("TYPE matnr"));
        assertTrue(result.notes().stream().anyMatch(n -> n.getTitle().contains("40")));
    }

    @Test
    void flagsVbukButDoesNotRewriteIt() {
        var result = service.applyRules("SELECT vbeln FROM vbuk INTO TABLE lt.");
        assertTrue(result.code().contains("FROM vbuk"));
        assertTrue(result.notes().stream().anyMatch(n -> n.getType() == com.s4cc.domain.NoteType.REVIEW));
    }

    @Test
    void flagsSelectWithoutOrderBy() {
        var result = service.applyRules("SELECT vbeln FROM vbak INTO TABLE lt.");
        assertTrue(result.notes().stream().anyMatch(n -> n.getReference().contains("SELECT_ORDER")));
    }

    @Test
    void reportsNoMatchInsteadOfPretendingSuccess() {
        var result = service.applyRules("WRITE: / 'hello'.");
        assertEquals(1, result.notes().size());
        assertTrue(result.notes().get(0).getTitle().contains("No deterministic rule"));
    }

    @Test
    void diffMarksAdditionsAndDeletions() {
        List<ApiDtos.DiffLine> diff = service.diff("a\nb\nc", "a\nB\nc");
        assertEquals(4, diff.size());
        assertEquals("del", diff.get(1).type());
        assertEquals("add", diff.get(2).type());
        assertEquals(2, diff.get(2).line());
    }

    @Test
    void diffHandlesTrailingNewline() {
        List<ApiDtos.DiffLine> diff = service.diff("a\n", "a\n");
        assertTrue(diff.stream().allMatch(d -> d.type().equals("same")));
    }
}
