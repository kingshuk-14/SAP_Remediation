package com.s4cc.service;

import java.util.ArrayList;
import java.util.List;

/** Line diff for display only. Long inputs are compared with a simple LCS over a bounded window. */
public final class TextDiff {

    private TextDiff() {
    }

    public record Line(String type, String text, int lineNo) {
    }

    public static List<Line> diff(String a, String b) {
        String[] A = a == null ? new String[0] : a.split("\n", -1);
        String[] B = b == null ? new String[0] : b.split("\n", -1);
        // Guard: full LCS on a huge file would be O(n*m) memory. Cap and fall back to a block replace.
        if ((long) A.length * B.length > 4_000_000L) {
            List<Line> out = new ArrayList<>();
            for (int i = 0; i < A.length; i++) out.add(new Line("del", A[i], i + 1));
            for (int i = 0; i < B.length; i++) out.add(new Line("add", B[i], i + 1));
            return out;
        }
        int[][] l = new int[A.length + 1][B.length + 1];
        for (int i = A.length - 1; i >= 0; i--) {
            for (int j = B.length - 1; j >= 0; j--) {
                l[i][j] = A[i].equals(B[j]) ? l[i + 1][j + 1] + 1 : Math.max(l[i + 1][j], l[i][j + 1]);
            }
        }
        List<Line> out = new ArrayList<>();
        int i = 0, j = 0;
        while (i < A.length && j < B.length) {
            if (A[i].equals(B[j])) {
                out.add(new Line("same", A[i], i + 1));
                i++;
                j++;
            } else if (l[i + 1][j] >= l[i][j + 1]) {
                out.add(new Line("del", A[i], i + 1));
                i++;
            } else {
                out.add(new Line("add", B[j], j + 1));
                j++;
            }
        }
        while (i < A.length) out.add(new Line("del", A[i++], i));
        while (j < B.length) out.add(new Line("add", B[j++], j));
        return out;
    }
}
