package com.s4cc.abap;

import java.util.ArrayList;
import java.util.List;

/**
 * The rule pack. Every rule is statement-local and declares what it removes.
 *
 * Only syntax modernisation that cannot change behaviour is AUTO. Anything that needs the surrounding
 * flow (header lines, dynpro, BDC), or that changes which table is read, is REVIEW or GUIDANCE — because
 * a text substitution there produces code that either fails to activate or, worse, activates and reads
 * the wrong data.
 */
public final class RuleRegistry {

    private RuleRegistry() {
    }

    private static final List<Rule> RULES = build();

    public static List<Rule> all() {
        return RULES;
    }

    public static Rule byId(String id) {
        return RULES.stream().filter(r -> r.getId().equals(id)).findFirst().orElse(null);
    }

    private static List<Rule> build() {
        List<Rule> rules = new ArrayList<>();

        // ---------- 7.40+ syntax modernisation (AUTO) ----------

        rules.add(Rule.builder("SYN-MOVE", "MOVE … TO … → assignment operator", Safety.AUTO,
                        "^MOVE\\s+(?!EXACT\\b)(.+?)\\s+TO\\s+([A-Za-z_<>][\\w<>\\-/\\[\\]\\$]*)$", "SYNTAX")
                .to(m -> m.group(2) + " = " + m.group(1))
                .removes("move", "to")
                .why("The assignment operator is the ABAP 7.40 replacement for MOVE; behaviour is identical for "
                        + "elementary and structured operands.")
                .note("ABAP 7.40: assignment operator")
                .build());

        rules.add(Rule.builder("SYN-COMPUTE", "COMPUTE … → direct assignment", Safety.AUTO,
                        "^COMPUTE\\s+([A-Za-z_][\\w\\-/\\[\\]\\$]*)\\s*=\\s*(.+)$", "SYNTAX")
                .to(m -> m.group(1) + " = " + m.group(2))
                .removes("compute")
                .why("COMPUTE was only ever decoration around an assignment. Removing it changes nothing.")
                .note("ABAP 7.40: arithmetic expressions")
                .build());

        rules.add(Rule.builder("SYN-DESCRIBE", "DESCRIBE TABLE … LINES → lines( )", Safety.AUTO,
                        "^DESCRIBE\\s+TABLE\\s+([\\w<>\\-/\\[\\]\\$]+)\\s+LINES\\s+([\\w<>\\-/\\[\\]\\$]+)$", "SYNTAX")
                .to(m -> m.group(2) + " = lines( " + m.group(1) + " )")
                .removes("describe", "table", "lines")
                .why("lines( ) is the built-in function form of DESCRIBE TABLE … LINES and returns the same count.")
                .note("ABAP 7.40: lines( )")
                .build());

        rules.add(Rule.builder("SYN-MOVECORR", "MOVE-CORRESPONDING → CORRESPONDING #( )", Safety.AUTO,
                        "^MOVE-CORRESPONDING\\s+([\\w<>\\-/\\[\\]\\$]+)\\s+TO\\s+([\\w<>\\-/\\[\\]\\$]+)$", "SYNTAX")
                .to(m -> m.group(2) + " = CORRESPONDING #( " + m.group(1) + " )")
                .removes("move", "corresponding", "to")
                .why("The constructor expression form maps fields by name exactly as MOVE-CORRESPONDING did; "
                        + "the KEEPING TARGET LINES variant is not matched and stays for review.")
                .note("ABAP 7.40: CORRESPONDING")
                .build());

        rules.add(Rule.builder("SYN-CONDENSE", "CONDENSE → condense( )", Safety.AUTO,
                        "^CONDENSE\\s+([\\w<>\\-/\\[\\]\\$]+)$", "SYNTAX")
                .to(m -> m.group(1) + " = condense( " + m.group(1) + " )")
                .removes("condense")
                .why("condense( ) is the function form; the default behaviour (remove leading blanks, collapse "
                        + "internal runs) matches the statement without additions.")
                .note("ABAP 7.40: condense( )")
                .build());

        rules.add(Rule.builder("SYN-ADD", "ADD … TO … → addition", Safety.AUTO,
                        "^ADD\\s+([\\w<>\\-/\\[\\]\\$]+)\\s+TO\\s+([\\w<>\\-/\\[\\]\\$]+)$", "SYNTAX")
                .to(m -> m.group(2) + " = " + m.group(2) + " + " + m.group(1))
                .removes("add", "to")
                .why("ADD a TO b is exactly b = b + a. The arithmetic statement forms are obsolete since 7.40.")
                .note("ABAP 7.40: arithmetic statements obsolete")
                .build());

        rules.add(Rule.builder("SYN-MULTIPLY", "MULTIPLY … BY … → multiplication", Safety.AUTO,
                        "^MULTIPLY\\s+([\\w<>\\-/\\[\\]\\$]+)\\s+BY\\s+([\\w<>\\-/\\[\\]\\$]+)$", "SYNTAX")
                .to(m -> m.group(2) + " = " + m.group(2) + " * " + m.group(1))
                .removes("multiply", "by")
                .why("MULTIPLY a BY b is exactly b = b * a.")
                .note("ABAP 7.40: arithmetic statements obsolete")
                .build());

        // ---------- S/4HANA simplification: field length ----------

        rules.add(Rule.builder("MATNR-DECL", "Hard-coded 18-char material field → TYPE matnr", Safety.AUTO,
                        "^(.*?)\\bTYPE\\s+C\\s+LENGTH\\s+18\\b(.*)$", "SIMPLIFICATION")
                .to(m -> {
                    // Only a field that is actually a material number may be retyped.
                    String whole = m.group(0).toLowerCase(java.util.Locale.ROOT);
                    if (!whole.contains("matnr") && !whole.contains("material")) return null;
                    return (m.group(1) + "TYPE matnr" + m.group(2)).replaceAll("\\s+", " ").trim();
                })
                .removes("type", "c", "length", "18")
                .why("MATNR is 40 characters in S/4HANA. Declaring a material number with an explicit 18-character "
                        + "length silently truncates values — the data type follows the extension automatically.")
                .note("Simplification List · Cross-topic · MATNR length extension")
                .build());

        // ---------- S/4HANA simplification (REVIEW: code change, but semantics need a human) ----------

        rules.add(Rule.builder("KONV-TABLE", "KONV read → PRCD_ELEMENTS (review)", Safety.REVIEW,
                        "^(.*\\bFROM\\s+)KONV\\b(.*)$", "SIMPLIFICATION")
                .to(m -> m.group(1) + "prcd_elements" + m.group(2))
                .removes("konv")
                .why("KONV was replaced by PRCD_ELEMENTS, but the structures are not compatible: field names, keys "
                        + "and access paths differ. This rewrite is offered for the simple read case only — confirm "
                        + "the field list and prefer the pricing result API where one exists.")
                .note("SAP Note 2220005 · pricing conditions in S/4HANA")
                .build());

        rules.add(Rule.builder("MB11-TCODE", "CALL TRANSACTION 'MB11' → 'MIGO' (review)", Safety.REVIEW,
                        "^(CALL\\s+TRANSACTION\\s+)'MB11'(.*)$", "SIMPLIFICATION")
                .to(m -> m.group(1) + "'MIGO'" + m.group(2))
                .removes("mb11")
                .why("MB11 does not exist in S/4HANA. Swapping the transaction code is not sufficient: MIGO has a "
                        + "different screen sequence, so the BDC field assignments and any SET PARAMETER values must "
                        + "be rebuilt and re-tested against the MIGO flow.")
                .note("Simplification List · MM-IM · goods movement transactions")
                .build());

        rules.add(Rule.builder("SEL-NOORDER", "SELECT without ORDER BY → ORDER BY PRIMARY KEY (review)", Safety.REVIEW,
                        "^(SELECT\\b(?!.*\\bORDER\\s+BY\\b)(?!.*\\bINTO\\s+TABLE\\b.*\\bUP\\s+TO\\b).*?)$", "QUALITY")
                .to(m -> m.group(1) + " ORDER BY PRIMARY KEY")
                .removes()
                .why("Unordered reads are non-deterministic once a statement is pushed to HANA. ORDER BY PRIMARY KEY "
                        + "is the conservative fix; it is only valid for transparent tables with a primary key, and it "
                        + "can change the order that downstream logic silently relied on.")
                .note("ATC check SELECT_ORDER · S/4HANA performance")
                .build());

        // ---------- GUIDANCE: no code change, structured TODO ----------

        guidance(rules, "VBUK-STATUS", "VBUK / VBUP status tables removed",
                "\\b(VBUK|VBUP)\\b",
                "Status fields moved to the document tables (VBAK/VBAP, LIKP/LIPS). There is no mechanical rename: "
                        + "each field has to be mapped individually, and header-level status aggregation changes shape. "
                        + "Map every field against the cookbook before touching the code.",
                "SAP Note 2258563 · VBUK/VBUP elimination");

        guidance(rules, "HEADER-LINE", "Internal table with header line",
                "\\bWITH\\s+HEADER\\s+LINE\\b|\\bOCCURS\\s+\\d+\\b|\\bTABLES\\b\\s+\\w+",
                "Header lines are not allowed in ABAP for Cloud Development and are a known source of ambiguity. "
                        + "The fix is structural: split the table from its work area and rewrite every implicit "
                        + "'table-field' access into an explicit work-area field. That cannot be done one statement "
                        + "at a time, so this block is emitted as a work item instead.",
                "ABAP language version · obsolete statements");

        guidance(rules, "BSEG-ACDOCA", "BSEG read → ACDOCA / CDS view",
                "\\bFROM\\s+BSEG\\b",
                "BSEG is a cluster table with no 1:1 successor. The replacement is ACDOCA (or the released CDS view "
                        + "over it), and the key and field semantics differ for every caller. Rewriting this needs the "
                        + "accounting owner, not a text substitution.",
                "Simplification List · FI-GL · universal journal");

        guidance(rules, "WRITE-LIST", "Classic list output (WRITE) not allowed in ABAP Cloud",
                "^WRITE\\b|\\bWRITE\\s*:",
                "List processing and dynpro are not part of the restricted language version. The report needs a "
                        + "different output layer (ALV via CL_SALV_TABLE or a RAP service) before this object can be "
                        + "declared cloud-ready.",
                "ABAP for Cloud Development · restricted language version");

        guidance(rules, "SUBMIT-EXPORT", "SUBMIT / EXPORT TO MEMORY",
                "^SUBMIT\\b|\\bEXPORT\\s+\\w+\\s+TO\\s+MEMORY\\b",
                "Cross-program calls and memory exports are not cloud-ready and are fragile across the conversion. "
                        + "Replace with an explicit interface (class or function module) called directly.",
                "ABAP language version · obsolete statements");

        return List.copyOf(rules);
    }

    private static void guidance(List<Rule> rules, String id, String title, String regex, String rationale,
                                 String noteRef) {
        rules.add(Rule.builder(id, title, Safety.GUIDANCE, regex, "GUIDANCE")
                .to(m -> null)
                .why(rationale)
                .note(noteRef)
                .build());
    }
}
