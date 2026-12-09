package com.s4cc.abap;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TransformerTest {

    @Test
    void keepsStringsWithPeriodsIntact() {
        String src = "DATA(txt) = 'a.b.c'.\nWRITE txt.\n";
        List<AbapParser.Segment> segs = AbapParser.split(src);
        long statements = segs.stream().filter(AbapParser.Segment::isStatement).count();
        assertEquals(2, statements, "the periods inside the literal must not split the statement");
    }

    @Test
    void moveBecomesAssignment() {
        Transformer.Output out = Transformer.transform("MOVE lv_a TO lv_b.\n");
        assertTrue(out.getCode().contains("lv_b = lv_a."));
        assertEquals(1, out.getAutoCount());
    }

    @Test
    void computeAndDescribeAreRewritten() {
        String src = "COMPUTE lv_x = lv_a + lv_b.\nDESCRIBE TABLE lt_it LINES lv_n.\n";
        Transformer.Output out = Transformer.transform(src);
        assertTrue(out.getCode().contains("lv_x = lv_a + lv_b."));
        assertTrue(out.getCode().contains("lv_n = lines( lt_it )."));
    }

    @Test
    void matnrLengthOnlyForMaterialFields() {
        Transformer.Output matnr = Transformer.transform("DATA lv_matnr TYPE c LENGTH 18.\n");
        assertTrue(matnr.getCode().contains("TYPE matnr"), matnr.getCode());

        Transformer.Output other = Transformer.transform("DATA lv_code TYPE c LENGTH 18.\n");
        assertFalse(other.getCode().contains("TYPE matnr"), "a non-material 18-char field must not be retyped");
        assertEquals(0, other.getAutoCount());
    }

    @Test
    void konvIsReviewNotAuto() {
        Transformer.Output out = Transformer.transform("SELECT * FROM konv INTO TABLE lt_konv.\n");
        assertEquals(0, out.getAutoCount(), "a table whose structure changed is never an automatic rewrite");
        assertEquals(1, out.getReviewCount());
        assertTrue(out.getCode().contains("prcd_elements"));
        assertTrue(out.getCode().contains("REVIEW REQUIRED"));
    }

    @Test
    void vbukIsGuidanceAndCodeUntouched() {
        String src = "SELECT * FROM vbuk INTO TABLE lt_status.\n";
        Transformer.Output out = Transformer.transform(src);
        assertEquals(0, out.getAutoCount());
        assertEquals(1, out.getGuidanceCount());
        assertTrue(out.getCode().contains("FROM vbuk"), "guidance must not silently rewrite the table");
        assertTrue(out.getCode().contains("TODO [VBUK-STATUS]"));
    }

    @Test
    void untransformedStatementsAreByteIdentical() {
        String src = "    \" a comment line\nDATA(lv_x) = 1.\n\n    IF lv_x = 1.\n      lv_x = 2.\n    ENDIF.\n";
        Transformer.Output out = Transformer.transform(src);
        assertEquals(src, out.getCode(), "no rule matched, so nothing may change — not even indentation");
    }

    @Test
    void outputIsAFixedPoint() {
        String src = "MOVE a TO b.\nCOMPUTE c = d + 1.\nDESCRIBE TABLE it LINES n.\n"
                + "CONDENSE lv_s.\nMOVE-CORRESPONDING s1 TO s2.\n";
        Transformer.Output first = Transformer.transform(src);
        assertTrue(first.isStable(), "second pass must not rewrite anything: " + first.getCode());
        Transformer.Output second = Transformer.transform(first.getCode());
        assertEquals(0, second.getAutoCount());
        assertEquals(first.getCode(), second.getCode());
    }

    @Test
    void lossCheckRejectsUnexplainedRemoval() {
        Rule rule = RuleRegistry.byId("SYN-MOVE");
        assertNull(Transformer.lossCheck("MOVE a TO b", "b = a", rule));
        assertNotNull(Transformer.lossCheck("MOVE a TO b", "= a", rule), "dropping the target operand must be rejected");
    }

    @Test
    void trailingCommentIsPreserved() {
        Transformer.Output out = Transformer.transform("MOVE a TO b. \" keep me\n");
        assertTrue(out.getCode().contains("\" keep me"), out.getCode());
        assertTrue(out.getCode().contains("b = a."));
    }

    @Test
    void selectWithoutOrderByGainsOneButNotTwice() {
        Transformer.Output out = Transformer.transform("SELECT * FROM mara INTO TABLE lt_mara.\n");
        assertEquals(1, out.getReviewCount());
        assertTrue(out.getCode().contains("ORDER BY PRIMARY KEY"));
        assertFalse(out.getCode().contains("ORDER BY PRIMARY KEY ORDER BY"));
    }
}
