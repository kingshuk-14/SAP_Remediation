package com.s4cc.service;

import com.s4cc.domain.*;
import com.s4cc.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Builds the deterministic demonstration programme: 268 Z/Y objects across eight modules,
 * 335 ATC findings, 12 impediments and three prepared ABAP artifacts.
 * Counts are derived from MODULE_PLANS — never hard-coded elsewhere.
 */
@Service
public class SampleDataService {

    /** code, label, color, plan [ready, remediated, in-progress, blocked, not-started], prefixes, suffixes */
    private record ModulePlan(ModuleCode code, int[] plan, String[] prefixes, String[] suffixes) {
    }

    private static final List<ModulePlan> MODULE_PLANS = List.of(
            new ModulePlan(ModuleCode.FI, new int[]{12, 24, 8, 4, 4},
                    new String[]{"ZFI_AP_", "ZFI_AR_", "ZFI_GL_", "ZFI_AA_"},
                    new String[]{"AGING_REPORT", "INVOICE_PRINT", "TAX_LEDGER", "BANK_STATEMENT", "ASSET_ROLLFORWARD",
                            "PAYMENT_PROPOSAL", "CREDIT_MEMO", "GL_RECON"}),
            new ModulePlan(ModuleCode.CO, new int[]{6, 16, 6, 3, 3},
                    new String[]{"ZCO_PCA_", "ZCO_CCA_", "ZCO_OPA_"},
                    new String[]{"COST_CENTER_ALLOC", "PROFIT_CENTER_REPORT", "ORDER_SETTLEMENT", "ACTIVITY_PRICE",
                            "MARGIN_ANALYSIS", "PRODUCT_COSTING"}),
            new ModulePlan(ModuleCode.MM, new int[]{8, 22, 8, 5, 5},
                    new String[]{"ZMM_PUR_", "ZMM_IM_", "ZMM_INV_"},
                    new String[]{"MB11_GOODS_MOVE", "STOCK_OVERVIEW", "PO_RELEASE", "GR_IR_MATCH", "VENDOR_EVAL",
                            "MATERIAL_LEDGER", "PRICE_CHANGE", "STOCK_AGING"}),
            new ModulePlan(ModuleCode.SD, new int[]{5, 18, 8, 4, 6},
                    new String[]{"ZSD_ORD_", "ZSD_DEL_", "ZSD_BIL_"},
                    new String[]{"PRICING_AUDIT", "DELIVERY_STATUS", "ORDER_CONFIRM", "BILLING_PLAN", "CREDIT_CHECK",
                            "REBATE_SETTLE", "TEXT_DETERMINE"}),
            new ModulePlan(ModuleCode.PP, new int[]{3, 12, 5, 2, 5},
                    new String[]{"ZPP_ORD_", "ZPP_MRP_", "ZPP_CAP_"},
                    new String[]{"PROD_ORDER_CONF", "MRP_LIST", "CAPACITY_PLAN", "BOM_EXPLODE", "ROUTING_CHECK",
                            "CONFIRM_INTERFACE"}),
            new ModulePlan(ModuleCode.WM, new int[]{1, 8, 4, 3, 6},
                    new String[]{"ZWM_TO_", "ZWM_BIN_", "ZWM_IF_"},
                    new String[]{"TRANSFER_ORDER", "BIN_STOCK", "WM_INTERFACE", "GOODS_MOVE_LOG", "HU_LABEL"}),
            new ModulePlan(ModuleCode.HR, new int[]{2, 8, 4, 1, 4},
                    new String[]{"ZHR_PY_", "ZHR_TM_", "ZHR_OM_"},
                    new String[]{"PAYROLL_EXTRACT", "TIME_EVAL", "ORG_REPORT", "MASTER_DATA_SYNC", "HEADCOUNT"}),
            new ModulePlan(ModuleCode.BASIS, new int[]{1, 10, 5, 3, 6},
                    new String[]{"ZBASIS_", "ZCC_", "ZIF_"},
                    new String[]{"JOB_MONITOR", "INTERFACE_FRAMEWORK", "AUTH_TRACE", "ARCHIVE_UTIL", "SYSTEM_LOG",
                            "TRANSPORT_CHECK"})
    );

    /** Simplification library used for classification and weighted sample generation. */
    private record Si(String key, String shortText, String check, String si, String ref, int pri, boolean auto,
                      Set<ModuleCode> modules, int weight) {
    }

    private static final Set<ModuleCode> ALL = EnumSet.allOf(ModuleCode.class);

    private static final List<Si> SI_LIB = List.of(
            new Si("konv", "KONV → PRCD_ELEMENTS", "Direct read of the KONV condition table",
                    "Simplified data model in pricing — KONV replaced by PRCD_ELEMENTS",
                    "SAP Note 2267308", 1, true, EnumSet.of(ModuleCode.SD, ModuleCode.FI, ModuleCode.CO), 30),
            new Si("vbuk", "VBUK / VBUP status", "Access to VBUK / VBUP document status tables",
                    "Status tables VBUK and VBUP removed — status moved to VBAK / VBAP",
                    "Simplification List · SD", 1, false, EnumSet.of(ModuleCode.SD), 24),
            new Si("matnr", "MATNR 40-char", "Hard-coded material number length of 18 characters",
                    "Material number field length extension from 18 to 40 characters",
                    "Simplification List · Cross", 1, true,
                    EnumSet.of(ModuleCode.MM, ModuleCode.PP, ModuleCode.WM, ModuleCode.SD), 32),
            new Si("mb11", "MB11 → MIGO", "Call of obsolete transaction MB11",
                    "Obsolete goods movement transactions replaced by MIGO",
                    "Simplification List · MM-IM", 2, true, EnumSet.of(ModuleCode.MM, ModuleCode.WM), 20),
            new Si("sel", "SELECT without ORDER BY", "SELECT statement without ORDER BY clause",
                    "Unstable result set — add ORDER BY for deterministic processing",
                    "ATC check · SELECT_ORDER", 3, true, ALL, 36),
            new Si("bseg", "BSEG direct access", "Direct read of the BSEG line item table",
                    "BSEG replaced by ACDOCA compatibility views in S/4HANA",
                    "Simplification List · FI", 1, false, EnumSet.of(ModuleCode.FI, ModuleCode.CO), 30),
            new Si("spau", "SPAU modification", "Custom modification flagged in SPAU",
                    "Modification adjustment required before upgrade", "SPAU / SPDD adjustment", 2, false, ALL, 24),
            new Si("badi", "Obsolete BAdI", "Implementation of an obsolete BAdI definition",
                    "BAdI replaced by enhancement spot — migrate implementation",
                    "Simplification List · Cross", 2, false,
                    EnumSet.of(ModuleCode.PP, ModuleCode.SD, ModuleCode.MM), 16),
            new Si("limit", "Hard-coded limits", "Hard-coded internal table or field limit",
                    "Clean Core: replace hard-coded limits with dynamic declarations",
                    "ATC check · HARDLIMIT", 3, true, ALL, 16),
            new Si("client", "Client-dependent logic", "Hard-coded client or plant in selection logic",
                    "Clean Core: remove hard-coded organisational defaults",
                    "Clean Core guideline", 2, false, ALL, 12)
    );

    /** Workbench artifacts pinned to real seeded objects so their findings resolve. */
    private record Anchor(String objectName, ModuleCode module, String type, String description) {
    }

    private static final List<Anchor> ANCHORS = List.of(
            new Anchor("ZSD_PRICING_AUDIT", ModuleCode.SD, "PROG", "pricing audit konv access"),
            new Anchor("ZSD_DELIVERY_STATUS", ModuleCode.SD, "PROG", "delivery status vbuk access"),
            new Anchor("ZMM_GOODS_MOVEMENT", ModuleCode.MM, "PROG", "goods movement mb11 matnr")
    );

    /** Findings that must exist for the three prepared artifacts — they mirror the notes in each file. */
    private static final Map<String, List<Si>> ANCHOR_FINDINGS = Map.of(
            "ZSD_PRICING_AUDIT", List.of(
                    new Si("konv", "KONV → PRCD_ELEMENTS", "Direct read of the KONV condition table",
                            "Simplified data model in pricing — KONV replaced by PRCD_ELEMENTS",
                            "SAP Note 2267308", 1, true, EnumSet.of(ModuleCode.SD), 1),
                    new Si("sel", "SELECT without ORDER BY", "SELECT statement without ORDER BY clause",
                            "Unstable result set — add ORDER BY for deterministic processing",
                            "ATC check · SELECT_ORDER", 3, true, ALL, 1)),
            "ZSD_DELIVERY_STATUS", List.of(
                    new Si("vbuk", "VBUK / VBUP status", "Access to VBUK / VBUP document status tables",
                            "Status tables VBUK and VBUP removed — status moved to VBAK / VBAP",
                            "Simplification List · SD", 1, false, EnumSet.of(ModuleCode.SD), 1)),
            "ZMM_GOODS_MOVEMENT", List.of(
                    new Si("matnr", "MATNR 40-char", "Hard-coded material number length of 18 characters",
                            "Material number field length extension from 18 to 40 characters",
                            "Simplification List · Cross", 1, true,
                            EnumSet.of(ModuleCode.MM, ModuleCode.PP, ModuleCode.WM, ModuleCode.SD), 1),
                    new Si("mb11", "MB11 → MIGO", "Call of obsolete transaction MB11",
                            "Obsolete goods movement transactions replaced by MIGO",
                            "Simplification List · MM-IM", 2, true, EnumSet.of(ModuleCode.MM, ModuleCode.WM), 1))
    );

    private final CustomObjectRepository objectRepo;
    private final AtcFindingRepository findingRepo;
    private final ImpedimentRepository impedimentRepo;
    private final ArtifactRepository artifactRepo;
    private final RemediationRunRepository runRepo;
    private final ProgramMetaRepository metaRepo;

    public SampleDataService(CustomObjectRepository objectRepo, AtcFindingRepository findingRepo,
                             ImpedimentRepository impedimentRepo, ArtifactRepository artifactRepo,
                             RemediationRunRepository runRepo, ProgramMetaRepository metaRepo) {
        this.objectRepo = objectRepo;
        this.findingRepo = findingRepo;
        this.impedimentRepo = impedimentRepo;
        this.artifactRepo = artifactRepo;
        this.runRepo = runRepo;
        this.metaRepo = metaRepo;
    }

    @Transactional
    public void reset() {
        runRepo.deleteAllInBatch();
        artifactRepo.deleteAllInBatch();
        findingRepo.deleteAllInBatch();
        objectRepo.deleteAllInBatch();
        impedimentRepo.deleteAllInBatch();
        seed();
    }

    @Transactional
    public void ensureSeeded() {
        if (objectRepo.count() == 0) {
            seed();
        }
    }

    private void seed() {
        Random rnd = new Random(20261208L);
        int seq = 1;

        for (ModulePlan mp : MODULE_PLANS) {
            List<ObjStatus> statuses = new ArrayList<>();
            ObjStatus[] order = {ObjStatus.READY, ObjStatus.REMEDIATED, ObjStatus.IN_PROGRESS,
                    ObjStatus.BLOCKED, ObjStatus.NOT_STARTED};
            for (int i = 0; i < mp.plan().length; i++) {
                for (int k = 0; k < mp.plan()[i]; k++) {
                    statuses.add(order[i]);
                }
            }
            Collections.shuffle(statuses, rnd);
            List<String> names = new ArrayList<>();
            List<String> descriptions = new ArrayList<>();
            List<String> types = new ArrayList<>();
            for (int i = 0; i < statuses.size(); i++) {
                String pre = mp.prefixes()[i % mp.prefixes().length];
                String suf = mp.suffixes()[i % mp.suffixes().length];
                String name = pre + suf;
                if (name.length() > 30) name = name.substring(0, 30);
                names.add(name);
                descriptions.add(suf.replace('_', ' ').toLowerCase(Locale.ROOT));
                types.add(i % 10 < 6 ? "PROG" : i % 10 < 8 ? "CLAS" : i % 10 < 9 ? "FUGR" : "INCLUDE");
            }

            // Pin the workbench artifacts onto real objects and force them REMEDIATED, swapping with an
            // existing REMEDIATED slot so the status multiset — and every dashboard total — is unchanged.
            List<Anchor> moduleAnchors = ANCHORS.stream().filter(a -> a.module() == mp.code()).toList();
            for (int k = 0; k < moduleAnchors.size(); k++) {
                Anchor anchor = moduleAnchors.get(k);
                names.set(k, anchor.objectName());
                descriptions.set(k, anchor.description());
                types.set(k, anchor.type());
                if (statuses.get(k) != ObjStatus.REMEDIATED) {
                    for (int j = 0; j < statuses.size(); j++) {
                        if (statuses.get(j) == ObjStatus.REMEDIATED) {
                            statuses.set(j, statuses.get(k));
                            statuses.set(k, ObjStatus.REMEDIATED);
                            break;
                        }
                    }
                }
            }

            for (int i = 0; i < statuses.size(); i++) {
                objectRepo.save(new CustomObject("OBJ-" + String.format("%03d", seq++), names.get(i), mp.code(),
                        types.get(i), statuses.get(i), descriptions.get(i)));
            }
        }

        List<CustomObject> objects = objectRepo.findAll();
        int fseq = 1;
        for (int idx = 0; idx < objects.size(); idx++) {
            CustomObject obj = objects.get(idx);
            List<Si> anchorSet = ANCHOR_FINDINGS.get(obj.getName());
            if (anchorSet != null) {
                for (Si si : anchorSet) {
                    findingRepo.save(finding(fseq++, obj, si));
                }
                continue;
            }
            List<Si> pool = new ArrayList<>();
            for (Si si : SI_LIB) {
                if (si.modules().contains(obj.getModule())) pool.add(si);
            }
            if (pool.isEmpty()) continue;
            List<Si> weighted = new ArrayList<>();
            for (Si si : pool) {
                for (int w = 0; w < si.weight(); w++) weighted.add(si);
            }
            Si pick = weighted.get(rnd.nextInt(weighted.size()));
            findingRepo.save(finding(fseq++, obj, pick));
            if (idx % 4 == 1) {
                Si second = weighted.get(rnd.nextInt(weighted.size()));
                findingRepo.save(finding(fseq++, obj, second));
            }
        }

        impedimentRepo.saveAll(impediments());
        artifactRepo.saveAll(artifacts());

        ProgramMeta meta = metaRepo.findById(1L).orElseGet(ProgramMeta::new);
        meta.setDataset("ZCC_DEMO_W1");
        meta.setSourceLabel("SAMPLE DATASET");
        meta.setTarget("S/4HANA 2023 FPS02");
        meta.setExportedAt(null);
        metaRepo.save(meta);
    }

    private AtcFinding finding(int seq, CustomObject obj, Si si) {
        return new AtcFinding("F-" + String.format("%03d", seq), obj.getName(), obj.getModule(), si.check(),
                si.shortText(), si.si(), si.ref(), si.pri(), si.auto(), "Sample");
    }

    private List<Impediment> impediments() {
        return List.of(
                new Impediment("IMP-01", Severity.CRITICAL, "Missing functional owner",
                        "14 FI objects have no signed-off functional owner; the review gate cannot close.",
                        ModuleCode.FI, "Unassigned", "—", ImpStatus.OPEN, 6),
                new Impediment("IMP-02", Severity.CRITICAL, "Obsolete table BSEG / KONV redesign needed",
                        "Two custom ALV reports read BSEG and KONV directly; ACDOCA / PRCD_ELEMENTS mapping needs functional sign-off.",
                        ModuleCode.FI, "A. Krishnan", "AK", ImpStatus.MITIGATING, 11),
                new Impediment("IMP-03", Severity.CRITICAL, "MATNR 40-char downstream interface",
                        "IDoc / PI partner still expects 18-character material numbers; field mapping not agreed.",
                        ModuleCode.MM, "R. Menon", "RM", ImpStatus.OPEN, 7),
                new Impediment("IMP-04", Severity.HIGH, "Deprecated transaction MB11 in custom dialog",
                        "ZMM_GOODS_MOVEMENT calls MB11 with SET PARAMETER; the MIGO replacement flow is not yet tested.",
                        ModuleCode.MM, "M. Weber", "MW", ImpStatus.OPEN, 4),
                new Impediment("IMP-05", Severity.HIGH, "Custom modification in SPAU",
                        "MV45AFZZ user exit blocks the 2023 FPS02 upgrade; adjustment is in progress with the SD lead.",
                        ModuleCode.SD, "S. Iyer", "SI", ImpStatus.MITIGATING, 9),
                new Impediment("IMP-06", Severity.HIGH, "VBUK replacement decision pending",
                        "Open orders report still reads VBUK; the target status model on VBAK / VBAP is not signed off.",
                        ModuleCode.SD, "S. Iyer", "SI", ImpStatus.OPEN, 5),
                new Impediment("IMP-07", Severity.HIGH, "HR payroll country version not available",
                        "Payroll country version for S/4HANA 2023 has not been delivered; 19 HR objects are parked.",
                        ModuleCode.HR, "P. Nair", "PN", ImpStatus.OPEN, 14),
                new Impediment("IMP-08", Severity.MEDIUM, "No test data for WM flows",
                        "WM unit test data is incomplete across 22 objects; test lead assigned and data refresh requested.",
                        ModuleCode.WM, "K. Bose", "KB", ImpStatus.MITIGATING, 3),
                new Impediment("IMP-09", Severity.MEDIUM, "ATC check variant missing for Basis",
                        "Variant ZS4_CC_2023 released and attached to the scan profile for all Basis objects.",
                        ModuleCode.BASIS, "T. Ghosh", "TG", ImpStatus.RESOLVED, 18),
                new Impediment("IMP-10", Severity.MEDIUM, "Export transport route not confirmed",
                        "No confirmed route for the manual transport of copies into DEV; the CTS owner must validate.",
                        ModuleCode.BASIS, "T. Ghosh", "TG", ImpStatus.OPEN, 2),
                new Impediment("IMP-11", Severity.HIGH, "PRCD_ELEMENTS join performance",
                        "Access path validated on a 40M-row copy; runtime is within the SLA after indexing.",
                        ModuleCode.SD, "A. Krishnan", "AK", ImpStatus.RESOLVED, 21),
                new Impediment("IMP-12", Severity.MEDIUM, "Obsolete BAdI used in PP confirmation",
                        "User exit on an obsolete BAdI; the replacement enhancement spot is not yet implemented.",
                        ModuleCode.PP, "V. Rao", "VR", ImpStatus.OPEN, 8)
        );
    }

    private List<Artifact> artifacts() {
        return List.of(
                pricingAudit(), deliveryStatus(), goodsMovement());
    }

    private Artifact pricingAudit() {
        Artifact a = new Artifact();
        a.setId("konv");
        a.setName("ZSD_PRICING_AUDIT.abap");
        a.setObjectName("ZSD_PRICING_AUDIT");
        a.setModule(ModuleCode.SD);
        a.setHours(6.5);
        a.setSample(true);
        a.setEccSource("""
                REPORT zsd_pricing_audit.

                TYPES: BEGIN OF ty_cond,
                         kposn TYPE konv-kposn,
                         kbetr TYPE konv-kbetr,
                         kwert TYPE konv-kwert,
                         waers TYPE konv-waers,
                       END OF ty_cond.

                DATA: lt_cond  TYPE STANDARD TABLE OF ty_cond,
                      ls_cond  TYPE ty_cond,
                      lv_knumv TYPE knumv.

                PARAMETERS: p_vbeln TYPE vbak-vbeln OBLIGATORY.

                START-OF-SELECTION.
                  SELECT SINGLE knumv FROM vbak INTO lv_knumv
                    WHERE vbeln = p_vbeln.

                  IF sy-subrc <> 0.
                    WRITE: / 'Sales order not found'.
                    RETURN.
                  ENDIF.

                  SELECT kposn kbetr kwert waers
                    FROM konv
                    INTO TABLE lt_cond
                    WHERE knumv = lv_knumv.

                  LOOP AT lt_cond INTO ls_cond.
                    WRITE: / ls_cond-kposn, ls_cond-kbetr,
                             ls_cond-kwert, ls_cond-waers.
                  ENDLOOP.""");
        a.setRemediatedSource("""
                REPORT zsd_pricing_audit.

                " S/4HANA: KONV is replaced by PRCD_ELEMENTS (SAP Note 2267308).
                " Field list is explicit; host variables escaped for ABAP SQL.
                TYPES: BEGIN OF ty_cond,
                         kposn TYPE prcd_elements-kposn,
                         kbetr TYPE prcd_elements-kbetr,
                         kwert TYPE prcd_elements-kwert,
                         waers TYPE prcd_elements-waers,
                       END OF ty_cond.

                DATA: lt_cond  TYPE STANDARD TABLE OF ty_cond,
                      lv_knumv TYPE knumv.

                PARAMETERS: p_vbeln TYPE vbak-vbeln OBLIGATORY.

                START-OF-SELECTION.
                  SELECT SINGLE knumv FROM vbak INTO @lv_knumv
                    WHERE vbeln = @p_vbeln.

                  IF sy-subrc <> 0.
                    WRITE: / 'Sales order not found'.
                    RETURN.
                  ENDIF.

                  SELECT kposn, kbetr, kwert, waers
                    FROM prcd_elements
                    INTO TABLE @DATA(lt_result)
                    WHERE knumv = @lv_knumv
                    ORDER BY kposn.

                  LOOP AT lt_result INTO DATA(ls_result).
                    WRITE: / ls_result-kposn, ls_result-kbetr,
                             ls_result-kwert, ls_result-waers.
                  ENDLOOP.""");
        a.getPreparedNotes().add(new RemediationNote("KONV replaced by PRCD_ELEMENTS",
                "SAP Note 2267308 · SD pricing data model",
                "Table and field types rebased to PRCD_ELEMENTS; result set ordered by condition item.",
                NoteType.AUTO, "P1,Auto-fix,Table"));
        a.getPreparedNotes().add(new RemediationNote("ABAP SQL released for S/4HANA",
                "ABAP SQL · host variables and comma lists",
                "Host variables escaped with @ and the field list rewritten for strict mode.",
                NoteType.AUTO, "Auto-fix,Syntax"));
        a.getPreparedNotes().add(new RemediationNote("Deterministic result order",
                "ATC check · SELECT_ORDER",
                "ORDER BY kposn added so downstream loop order is stable.",
                NoteType.AUTO, "P3,Auto-fix"));
        return a;
    }

    private Artifact deliveryStatus() {
        Artifact a = new Artifact();
        a.setId("vbuk");
        a.setName("ZSD_DELIVERY_STATUS.abap");
        a.setObjectName("ZSD_DELIVERY_STATUS");
        a.setModule(ModuleCode.SD);
        a.setHours(5.0);
        a.setSample(true);
        a.setEccSource("""
                REPORT zsd_delivery_status_legacy.

                TYPES: BEGIN OF ty_status,
                         vbeln TYPE vbuk-vbeln,
                         lfsta TYPE vbuk-lfsta,
                         lfstk TYPE vbuk-lfstk,
                         wbstk TYPE vbuk-wbstk,
                       END OF ty_status.

                DATA: lt_status TYPE STANDARD TABLE OF ty_status,
                      ls_status TYPE ty_status.

                SELECT-OPTIONS s_vbeln FOR vbuk-vbeln.

                START-OF-SELECTION.
                  SELECT vbeln lfsta lfstk wbstk
                    FROM vbuk
                    INTO TABLE lt_status
                    WHERE vbeln IN s_vbeln.

                  IF sy-subrc <> 0.
                    WRITE: / 'No document status found'.
                    RETURN.
                  ENDIF.

                  LOOP AT lt_status INTO ls_status.
                    CASE ls_status-lfsta.
                      WHEN 'C'.
                        WRITE: / ls_status-vbeln, 'Delivery complete'.
                      WHEN 'B'.
                        WRITE: / ls_status-vbeln, 'Delivery partially complete'.
                      WHEN OTHERS.
                        WRITE: / ls_status-vbeln, 'Delivery open'.
                    ENDCASE.
                  ENDLOOP.""");
        a.setRemediatedSource("""
                REPORT zsd_delivery_status_legacy.

                " S/4HANA: VBUK is no longer filled. Sales order status lives on VBAK;
                " delivery status on LIKP / VBRK. Read the document tables instead.
                TYPES: BEGIN OF ty_status,
                         vbeln TYPE vbak-vbeln,
                         lfsta TYPE vbak-lfsta,
                         lfstk TYPE vbak-lfstk,
                         wbstk TYPE vbak-wbstk,
                       END OF ty_status.

                DATA: lt_status TYPE STANDARD TABLE OF ty_status,
                      ls_status TYPE ty_status.

                SELECT-OPTIONS s_vbeln FOR vbak-vbeln.

                START-OF-SELECTION.
                  SELECT vbeln, lfsta, lfstk, wbstk
                    FROM vbak
                    INTO TABLE @DATA(lt_db)
                    WHERE vbeln IN @s_vbeln
                    ORDER BY vbeln.

                  IF sy-subrc <> 0.
                    WRITE: / 'No document status found'.
                    RETURN.
                  ENDIF.

                  LOOP AT lt_db INTO DATA(ls_db).
                    CASE ls_db-lfsta.
                      WHEN 'C'.
                        WRITE: / ls_db-vbeln, 'Delivery complete'.
                      WHEN 'B'.
                        WRITE: / ls_db-vbeln, 'Delivery partially complete'.
                      WHEN OTHERS.
                        WRITE: / ls_db-vbeln, 'Delivery open'.
                    ENDCASE.
                  ENDLOOP.""");
        a.getPreparedNotes().add(new RemediationNote("VBUK / VBUP status tables removed",
                "Simplification List · SD status tables",
                "Report reads VBAK header status fields directly; VBUK is no longer filled in S/4HANA.",
                NoteType.AUTO, "P1,Table"));
        a.getPreparedNotes().add(new RemediationNote("Functional sign-off on status semantics",
                "Simplification List · SD",
                "Confirm LFSTA / LFSTK mapping with the SD functional owner before transport. Compatibility views may return empty.",
                NoteType.REVIEW, "Manual review,P1"));
        return a;
    }

    private Artifact goodsMovement() {
        Artifact a = new Artifact();
        a.setId("mb11");
        a.setName("ZMM_GOODS_MOVEMENT.abap");
        a.setObjectName("ZMM_GOODS_MOVEMENT");
        a.setModule(ModuleCode.MM);
        a.setHours(8.0);
        a.setSample(true);
        a.setEccSource("""
                REPORT zmm_goods_movement.

                DATA: lv_matnr   TYPE c LENGTH 18,
                      lv_mblnr   TYPE mblnr,
                      ls_header  TYPE bapi2017_gm_head_01,
                      ls_headret TYPE bapi2017_gm_head_ret,
                      lt_item    TYPE STANDARD TABLE OF bapi2017_gm_item_create,
                      lt_return  TYPE STANDARD TABLE OF bapiret2.

                PARAMETERS: p_matnr TYPE matnr OBLIGATORY,
                            p_werks TYPE werks_d OBLIGATORY,
                            p_menge TYPE menge_d OBLIGATORY.

                START-OF-SELECTION.
                * ECC material numbers are exactly 18 characters
                  lv_matnr = p_matnr.
                  IF strlen( lv_matnr ) <> 18.
                    WRITE: / 'Invalid material number length'.
                    RETURN.
                  ENDIF.

                  ls_header-pstng_date = sy-datum.
                  ls_header-doc_date   = sy-datum.

                  APPEND VALUE #( material  = lv_matnr
                                  plant     = p_werks
                                  entry_qnt = p_menge
                                  entry_uom = 'EA'
                                  move_type = '311' ) TO lt_item.

                * Post the transfer posting through the legacy dialog transaction
                  SET PARAMETER ID 'MAT' FIELD lv_matnr.
                  SET PARAMETER ID 'WRK' FIELD p_werks.
                  CALL TRANSACTION 'MB11' AND SKIP FIRST SCREEN.

                  CALL FUNCTION 'BAPI_GOODSMVT_CREATE'
                    EXPORTING
                      goodsmvt_header  = ls_header
                      goodsmvt_code    = '04'
                    IMPORTING
                      goodsmvt_headret = ls_headret
                    TABLES
                      goodsmvt_item    = lt_item
                      return           = lt_return.""");
        a.setRemediatedSource("""
                REPORT zmm_goods_movement.

                " S/4HANA: MATNR is 40 characters. MB11 is obsolete — use MIGO for
                " dialog or BAPI_GOODSMVT_CREATE for background postings.
                DATA: lv_matnr   TYPE matnr,
                      lv_mblnr   TYPE mblnr,
                      ls_header  TYPE bapi2017_gm_head_01,
                      ls_headret TYPE bapi2017_gm_head_ret,
                      lt_item    TYPE STANDARD TABLE OF bapi2017_gm_item_create,
                      lt_return  TYPE STANDARD TABLE OF bapiret2.

                PARAMETERS: p_matnr TYPE matnr OBLIGATORY,
                            p_werks TYPE werks_d OBLIGATORY,
                            p_menge TYPE menge_d OBLIGATORY.

                START-OF-SELECTION.
                * No fixed 18-character assumption; validate the value only
                  lv_matnr = p_matnr.
                  IF lv_matnr IS INITIAL.
                    WRITE: / 'Material number is required'.
                    RETURN.
                  ENDIF.

                  ls_header-pstng_date = sy-datum.
                  ls_header-doc_date   = sy-datum.

                  APPEND VALUE #( material  = lv_matnr
                                  plant     = p_werks
                                  entry_qnt = p_menge
                                  entry_uom = 'EA'
                                  move_type = '311' ) TO lt_item.

                  CALL FUNCTION 'BAPI_GOODSMVT_CREATE'
                    EXPORTING
                      goodsmvt_header  = ls_header
                      goodsmvt_code    = '04'
                    IMPORTING
                      goodsmvt_headret = ls_headret
                    TABLES
                      goodsmvt_item    = lt_item
                      return           = lt_return.

                  IF line_exists( lt_return[ type = 'E' ] ).
                    WRITE: / 'Goods movement failed'.
                    RETURN.
                  ENDIF.

                  COMMIT WORK AND WAIT.
                  WRITE: / 'Material document created', ls_headret-mat_doc.""");
        a.getPreparedNotes().add(new RemediationNote("Material number length extended to 40",
                "Simplification List · Cross-topic",
                "Field typed as MATNR; hard-coded 18-character length check removed.",
                NoteType.AUTO, "P1,Auto-fix"));
        a.getPreparedNotes().add(new RemediationNote("Obsolete transaction MB11 replaced",
                "Simplification List · MM-IM",
                "Dialog call replaced with the MIGO flow; background posting stays on BAPI_GOODSMVT_CREATE.",
                NoteType.AUTO, "P2,Auto-fix"));
        a.getPreparedNotes().add(new RemediationNote("Commit and error handling added",
                "Clean Core · LUW handling",
                "COMMIT WORK AND WAIT after the BAPI, with an explicit error branch on BAPIRET2.",
                NoteType.AUTO, "Auto-fix"));
        a.getPreparedNotes().add(new RemediationNote("Movement type 311 validation",
                "Functional review",
                "Confirm the fixed movement type and plant authorisation with MM before sign-off.",
                NoteType.REVIEW, "Manual review"));
        return a;
    }
}
