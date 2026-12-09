package com.s4cc.abap;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits ABAP source into statements and pass-through text.
 *
 * A statement ends at a period that is outside every literal ('…', |…|, `…`) and outside a comment.
 * Comment-only lines, blank lines and any trailing text after a period are kept verbatim so that
 * untouched code is emitted byte-for-byte — nothing is reformatted that a rule did not rewrite.
 */
public final class AbapParser {

    private AbapParser() {
    }

    /** One source segment: either a statement, or text that is passed through unchanged. */
    public static final class Segment {
        private final String raw;
        private final int startLine;
        private final boolean statement;
        private final String trailingComment;

        Segment(String raw, int startLine, boolean statement, String trailingComment) {
            this.raw = raw;
            this.startLine = startLine;
            this.statement = statement;
            this.trailingComment = trailingComment;
        }

        public String getRaw() { return raw; }
        public int getStartLine() { return startLine; }
        public boolean isStatement() { return statement; }
        public String getTrailingComment() { return trailingComment; }

        /** Statement text with its trailing comment removed and whitespace collapsed to single spaces. */
        public String normalised() {
            String t = raw;
            if (trailingComment != null && t.endsWith(trailingComment)) {
                t = t.substring(0, t.length() - trailingComment.length());
            }
            t = t.replaceAll("\\s+", " ").trim();
            if (t.endsWith(".")) t = t.substring(0, t.length() - 1).trim();
            return t;
        }
    }

    public static List<Segment> split(String source) {
        List<Segment> out = new ArrayList<>();
        if (source == null || source.isEmpty()) return out;

        StringBuilder buf = new StringBuilder();
        StringBuilder passthrough = new StringBuilder();
        int line = 1;
        int bufStart = 1;
        int passStart = 1;
        boolean inString = false;   // '...'
        boolean inTemplate = false; // |...|
        boolean inChar = false;     // `...`
        boolean inLineComment = false;
        boolean seenContent = false;

        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';

            if (inLineComment) {
                buf.append(c);
                if (c == '\n') {
                    inLineComment = false;
                    line++;
                }
                continue;
            }

            if (inString) {
                buf.append(c);
                if (c == '\'' && next == '\'') {
                    buf.append(next);
                    i++;
                } else if (c == '\'') {
                    inString = false;
                }
                if (c == '\n') line++;
                continue;
            }

            if (inTemplate) {
                buf.append(c);
                if (c == '\\' && next == '|') {
                    buf.append(next);
                    i++;
                } else if (c == '|') {
                    inTemplate = false;
                }
                if (c == '\n') line++;
                continue;
            }

            if (inChar) {
                buf.append(c);
                if (c == '`') inChar = false;
                if (c == '\n') line++;
                continue;
            }

            // Not inside anything: check for the start of a literal or comment.
            if (c == '\'') {
                inString = true;
                buf.append(c);
                markContent(buf, passthrough, seenContent);
                seenContent = true;
                continue;
            }
            if (c == '|') {
                inTemplate = true;
                buf.append(c);
                markContent(buf, passthrough, seenContent);
                seenContent = true;
                continue;
            }
            if (c == '`') {
                inChar = true;
                buf.append(c);
                markContent(buf, passthrough, seenContent);
                seenContent = true;
                continue;
            }
            if (c == '"') {
                inLineComment = true;
                buf.append(c);
                // A quote marks content only when code precedes it on the line. Otherwise the line is a
                // full-line comment and must pass through untouched, never merge with the next statement.
                if (seenContent) markContent(buf, passthrough, true);
                continue;
            }

            if (c == '.') {
                buf.append(c);
                String raw = buf.toString();
                // A statement that is only a comment/blank line is not a statement.
                if (hasCode(raw)) {
                    out.add(new Segment(raw, bufStart, true, trailingCommentOf(raw)));
                } else {
                    flushPassthrough(out, passthrough, passStart);
                    out.add(new Segment(raw, bufStart, false, null));
                }
                buf.setLength(0);
                seenContent = false;
                bufStart = line;
                continue;
            }

            if (c == '\n') {
                // After a statement closes the buffer is empty; that newline belongs to pass-through text,
                // otherwise every statement would gain a leading blank line.
                if (!seenContent || buf.length() == 0) {
                    seenContent = false;
                    // Nothing but blanks or a comment on this line: keep the whole line, newline included.
                    buf.append(c);
                    if (passthrough.length() == 0) passStart = bufStart;
                    passthrough.append(buf);
                    buf.setLength(0);
                    line++;
                    bufStart = line;
                    continue;
                }
                buf.append(c);
                line++;
                continue;
            }

            if (!seenContent && c == '*') {
                // '*' in column 1 (after blanks) is a comment line, not multiplication.
                buf.append(c);
                continue;
            }
            if (!seenContent && !Character.isWhitespace(c)) {
                seenContent = true;
                flushPassthrough(out, passthrough, passStart);
                bufStart = line;
            }
            buf.append(c);
        }

        if (buf.length() > 0) {
            if (hasCode(buf.toString())) {
                out.add(new Segment(buf.toString(), bufStart, true, trailingCommentOf(buf.toString())));
            } else {
                if (passthrough.length() == 0) passStart = bufStart;
                passthrough.append(buf);
                out.add(new Segment(passthrough.toString(), passStart, false, null));
                passthrough.setLength(0);
            }
        } else {
            flushPassthrough(out, passthrough, passStart);
        }
        return out;
    }

    private static void markContent(StringBuilder buf, StringBuilder passthrough, boolean seenContent) {
        if (!seenContent) flushPassthroughStatic(passthrough);
    }

    private static void flushPassthroughStatic(StringBuilder passthrough) {
        passthrough.setLength(0);
    }

    private static void flushPassthrough(List<Segment> out, StringBuilder passthrough, int startLine) {
        if (passthrough.length() == 0) return;
        out.add(new Segment(passthrough.toString(), startLine, false, null));
        passthrough.setLength(0);
    }

    /** True when the segment holds actual ABAP code rather than only comments/blanks. */
    private static boolean hasCode(String raw) {
        String t = raw;
        int quote = indexOfComment(t);
        if (quote >= 0) t = t.substring(0, quote);
        for (String l : t.split("\n", -1)) {
            String s = l.trim();
            if (s.isEmpty() || s.startsWith("*")) continue;
            return true;
        }
        return false;
    }

    /** Index of a trailing " comment that is outside every literal, or -1. */
    static int indexOfComment(String s) {
        boolean inString = false, inTemplate = false, inChar = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            char next = i + 1 < s.length() ? s.charAt(i + 1) : '\0';
            if (inString) {
                if (c == '\'' && next == '\'') i++;
                else if (c == '\'') inString = false;
                continue;
            }
            if (inTemplate) {
                if (c == '\\' && next == '|') i++;
                else if (c == '|') inTemplate = false;
                continue;
            }
            if (inChar) {
                if (c == '`') inChar = false;
                continue;
            }
            if (c == '\'') inString = true;
            else if (c == '|') inTemplate = true;
            else if (c == '`') inChar = true;
            else if (c == '"') return i;
        }
        return -1;
    }

    private static String trailingCommentOf(String raw) {
        int idx = indexOfComment(raw);
        if (idx < 0) return null;
        String comment = raw.substring(idx);
        // Only treat it as a trailing comment when there is code before it on the same logical line.
        String before = raw.substring(0, idx);
        String lastLine = before.contains("\n") ? before.substring(before.lastIndexOf('\n') + 1) : before;
        return lastLine.trim().isEmpty() ? null : comment;
    }
}
