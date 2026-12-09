package com.s4cc.abap;

import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One rewrite rule. A rule may only remove words it declares, and every removed word must either be
 * declared or still present in the output — the engine enforces that before accepting a rewrite.
 */
public final class Rule {

    private final String id;
    private final String title;
    private final Safety safety;
    private final Pattern pattern;
    private final Function<Matcher, String> replacement;
    private final String rationale;
    private final String noteRef;
    private final Set<String> allowedRemovals;
    private final String category;

    public Rule(String id, String title, Safety safety, String regex, Function<Matcher, String> replacement,
                String rationale, String noteRef, Set<String> allowedRemovals, String category) {
        this.id = id;
        this.title = title;
        this.safety = safety;
        this.pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        this.replacement = replacement;
        this.rationale = rationale;
        this.noteRef = noteRef;
        this.allowedRemovals = allowedRemovals;
        this.category = category;
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public Safety getSafety() { return safety; }
    public String getRationale() { return rationale; }
    public String getNoteRef() { return noteRef; }
    public String getCategory() { return category; }
    public Set<String> getAllowedRemovals() { return allowedRemovals; }

    /** Returns the replacement statement text (no trailing period), or null when the statement does not match. */
    public String apply(String normalised) {
        Matcher m = pattern.matcher(normalised);
        // Guidance patterns are written as 'find' expressions (they look for a construct anywhere in the
        // statement); rewrite patterns must match the whole statement so a partial match can never be applied.
        boolean matched = safety == Safety.GUIDANCE ? m.find() : m.matches();
        if (!matched) return null;
        if (safety == Safety.GUIDANCE) return "";
        String out = replacement.apply(m);
        return out == null ? null : out.trim();
    }

    public static Builder builder(String id, String title, Safety safety, String regex, String category) {
        return new Builder(id, title, safety, regex, category);
    }

    public static final class Builder {
        private final String id;
        private final String title;
        private final Safety safety;
        private final String regex;
        private final String category;
        private Function<Matcher, String> replacement;
        private String rationale = "";
        private String noteRef = "";
        private final Set<String> removals = new java.util.LinkedHashSet<>();

        Builder(String id, String title, Safety safety, String regex, String category) {
            this.id = id;
            this.title = title;
            this.safety = safety;
            this.regex = regex;
            this.category = category;
        }

        public Builder to(Function<Matcher, String> fn) {
            this.replacement = fn;
            return this;
        }

        public Builder why(String rationale) {
            this.rationale = rationale;
            return this;
        }

        public Builder note(String noteRef) {
            this.noteRef = noteRef;
            return this;
        }

        public Builder removes(String... words) {
            this.removals.addAll(List.of(words));
            return this;
        }

        public Rule build() {
            if (replacement == null) throw new IllegalStateException("Rule " + id + " has no replacement");
            return new Rule(id, title, safety, regex, replacement, rationale, noteRef, removals, category);
        }
    }
}
