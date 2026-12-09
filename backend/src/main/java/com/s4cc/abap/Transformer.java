package com.s4cc.abap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Applies the rule pack to a source file and proves what it did.
 *
 * Two guarantees this engine enforces, because nothing here has seen an ABAP compiler:
 *  1. No silent loss — for every rewritten statement, each word removed must be declared by the rule or still
 *     present in the output. A rewrite that fails this check is rejected and the original statement is kept.
 *  2. Idempotency — a second pass over the output must produce no further AUTO rewrites. If it does, the rule
 *     is emitting something it should have matched again, and the run is marked unstable.
 */
public final class Transformer {

    private Transformer() {
    }

    public static final class Change {
        private final int line;
        private final String ruleId;
        private final String ruleTitle;
        private final Safety safety;
        private final String before;
        private final String after;
        private final String rationale;
        private final String noteRef;

        Change(int line, String ruleId, String ruleTitle, Safety safety, String before, String after,
               String rationale, String noteRef) {
            this.line = line;
            this.ruleId = ruleId;
            this.ruleTitle = ruleTitle;
            this.safety = safety;
            this.before = before;
            this.after = after;
            this.rationale = rationale;
            this.noteRef = noteRef;
        }

        public int getLine() { return line; }
        public String getRuleId() { return ruleId; }
        public String getRuleTitle() { return ruleTitle; }
        public Safety getSafety() { return safety; }
        public String getBefore() { return before; }
        public String getAfter() { return after; }
        public String getRationale() { return rationale; }
        public String getNoteRef() { return noteRef; }
    }

    public static final class Output {
        private final String code;
        private final List<Change> changes;
        private final List<String> rejected;
        private final int autoCount;
        private final int reviewCount;
        private final int guidanceCount;
        private final boolean stable;
        private final int residualReviewItems;

        Output(String code, List<Change> changes, List<String> rejected, int autoCount, int reviewCount,
               int guidanceCount, boolean stable, int residualReviewItems) {
            this.code = code;
            this.changes = changes;
            this.rejected = rejected;
            this.autoCount = autoCount;
            this.reviewCount = reviewCount;
            this.guidanceCount = guidanceCount;
            this.stable = stable;
            this.residualReviewItems = residualReviewItems;
        }

        public String getCode() { return code; }
        public List<Change> getChanges() { return changes; }
        public List<String> getRejected() { return rejected; }
        public int getAutoCount() { return autoCount; }
        public int getReviewCount() { return reviewCount; }
        public int getGuidanceCount() { return guidanceCount; }
        public boolean isStable() { return stable; }
        public int getResidualReviewItems() { return residualReviewItems; }
    }

    public static Output transform(String source) {
        return transform(source, true);
    }

    private static Output transform(String source, boolean checkStability) {
        List<AbapParser.Segment> segments = AbapParser.split(source);
        StringBuilder out = new StringBuilder(source.length() + 256);
        List<Change> changes = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        int auto = 0, review = 0, guidance = 0;
        int residual = 0;

        for (AbapParser.Segment seg : segments) {
            if (!seg.isStatement()) {
                out.append(seg.getRaw());
                continue;
            }
            String norm = seg.normalised();
            String indent = leadingWhitespace(seg.getRaw());
            String comment = seg.getTrailingComment() == null ? "" : "  " + seg.getTrailingComment().trim();

            Rule applied = null;
            String replacement = null;
            boolean accepted = false;

            // Guidance first (it never edits code, and the biggest problem should win the statement),
            // then the safe rewrites, then the ones that need a human.
            for (Rule rule : orderedRules()) {
                String candidate = rule.apply(norm);
                if (candidate == null) continue;

                if (rule.getSafety() == Safety.GUIDANCE) {
                    applied = rule;
                    replacement = null;
                    accepted = true;
                    break;
                }

                if (rule.getSafety() == Safety.AUTO) {
                    String why = lossCheck(norm, candidate, rule);
                    if (why != null) {
                        rejected.add("line " + seg.getStartLine() + " · " + rule.getId() + " rejected: " + why);
                        continue;
                    }
                }
                applied = rule;
                replacement = candidate;
                accepted = true;
                break;
            }

            if (!accepted || applied == null) {
                out.append(seg.getRaw());
                if (seg.getRaw().trim().endsWith(".")) out.append('\n');
                continue;
            }

            switch (applied.getSafety()) {
                case AUTO -> {
                    out.append(indent).append(replacement).append('.').append(comment).append('\n');
                    auto++;
                    changes.add(new Change(seg.getStartLine(), applied.getId(), applied.getTitle(),
                            Safety.AUTO, norm + ".", replacement + ".", applied.getRationale(), applied.getNoteRef()));
                }
                case REVIEW -> {
                    out.append(indent).append(replacement).append('.').append(comment).append('\n');
                    out.append(indent).append("\" >>> REVIEW REQUIRED [").append(applied.getId()).append("] ")
                            .append(oneLine(applied.getRationale())).append(" (").append(applied.getNoteRef())
                            .append(")\n");
                    review++;
                    residual++;
                    changes.add(new Change(seg.getStartLine(), applied.getId(), applied.getTitle(),
                            Safety.REVIEW, norm + ".", replacement + ".",
                            applied.getRationale(), applied.getNoteRef()));
                }
                case GUIDANCE -> {
                    out.append(seg.getRaw());
                    if (seg.getRaw().trim().endsWith(".")) out.append('\n');
                    out.append(indent).append("\" >>> TODO [").append(applied.getId()).append("] ")
                            .append(applied.getTitle()).append(" — ")
                            .append(oneLine(applied.getRationale())).append(" (").append(applied.getNoteRef())
                            .append(")\n");
                    guidance++;
                    residual++;
                    changes.add(new Change(seg.getStartLine(), applied.getId(), applied.getTitle(),
                            Safety.GUIDANCE, norm + ".", norm + ".", applied.getRationale(), applied.getNoteRef()));
                }
                default -> out.append(seg.getRaw());
            }
        }

        String result = out.toString();
        boolean stable = true;
        if (checkStability) {
            // The output must be a fixed point for AUTO rules: a second pass may not rewrite anything new.
            Output second = transform(result, false);
            stable = second.getAutoCount() == 0;
        }
        return new Output(result, changes, rejected, auto, review, guidance, stable, residual);
    }

    /**
     * A rewrite may only drop words the rule declared, or words that survive elsewhere in the output.
     * Returns null when the rewrite is accountable, otherwise the reason it is not.
     */
    static String lossCheck(String before, String after, Rule rule) {
        Set<String> b = words(before);
        Set<String> a = words(after);
        Set<String> allowed = new LinkedHashSet<>();
        for (String s : rule.getAllowedRemovals()) allowed.add(s.toLowerCase(Locale.ROOT));

        for (String w : b) {
            if (a.contains(w)) continue;
            if (allowed.contains(w)) continue;
            return "word '" + w + "' would disappear";
        }
        return null;
    }

    private static List<Rule> orderedRules() {
        List<Rule> ordered = new ArrayList<>();
        for (Safety safety : new Safety[]{Safety.GUIDANCE, Safety.AUTO, Safety.REVIEW}) {
            for (Rule r : RuleRegistry.all()) {
                if (r.getSafety() == safety) ordered.add(r);
            }
        }
        return ordered;
    }

    private static Set<String> words(String s) {
        Set<String> out = new LinkedHashSet<>();
        for (String w : s.split("[^A-Za-z0-9_]+")) {
            if (!w.isEmpty()) out.add(w.toLowerCase(Locale.ROOT));
        }
        return out;
    }

    private static String leadingWhitespace(String raw) {
        int i = 0;
        while (i < raw.length() && (raw.charAt(i) == ' ' || raw.charAt(i) == '\t')) i++;
        return raw.substring(0, i);
    }

    private static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    /** Rule ids that fired, with counts — used for the changelog. */
    public static Map<String, Integer> ruleHistogram(List<Change> changes) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Change c : changes) out.merge(c.getRuleId(), 1, Integer::sum);
        return out;
    }
}
