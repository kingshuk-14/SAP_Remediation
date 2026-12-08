package com.s4cc.service;

import com.s4cc.domain.AtcFinding;
import com.s4cc.domain.ModuleCode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ImportServiceTest {

    private final ImportService service = new ImportService(null, null, null, null);

    @Test
    void parsesQuotedCsvWithSemicolons() {
        String csv = "Object;Module;Finding;Priority\nZFI_AP_AGING;FI;\"Direct read of BSEG, custom\";1\n";
        List<List<String>> rows = service.parseCsv(csv);
        assertEquals(2, rows.size());
        assertEquals("Direct read of BSEG, custom", rows.get(1).get(2));
    }

    @Test
    void mapsHeadersAndInfersModuleFromPrefix() {
        String csv = "Object,Report,Message,Priority,Reference\n"
                + "ZMM_STOCK_OVERVIEW,X,Hard-coded material number length,1,MATNR extension\n"
                + "ZSD_PRICING_AUDIT,Y,Direct read of KONV,1,SAP Note 2267308\n";
        List<AtcFinding> findings = service.mapRows(service.parseCsv(csv), "test.csv");
        assertEquals(2, findings.size());
        assertEquals(ModuleCode.MM, findings.get(0).getModule());
        assertEquals(ModuleCode.SD, findings.get(1).getModule());
        assertTrue(findings.get(1).isAutoFix());
    }

    @Test
    void normalisesPriorities() {
        assertEquals(1, ImportService.normalisePriority("P1"));
        assertEquals(1, ImportService.normalisePriority("Critical"));
        assertEquals(2, ImportService.normalisePriority("2"));
        assertEquals(2, ImportService.normalisePriority("medium"));
        assertEquals(3, ImportService.normalisePriority("low"));
    }

    @Test
    void headerlessRowsUsePositionalOrder() {
        List<List<String>> rows = List.of(
                List.of("ZFI_GL_RECON", "FI", "Direct read of BSEG", "1", "ACDOCA"));
        List<AtcFinding> findings = service.mapRows(rows, "positional.csv");
        assertEquals(1, findings.size());
        assertEquals(ModuleCode.FI, findings.get(0).getModule());
        assertEquals("ACDOCA", findings.get(0).getRef());
    }
}
