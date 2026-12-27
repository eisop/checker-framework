// The Index Checker relates `'a' + i` to the length of the array, with an offset for the literal.

public class EisopIssue3189 {
    static void remainder(char[] c) {
        for (int i = 0; i < c.length; i++) {
            c[i] = (char) ('a' + (i % 26));
        }
    }

    static void sum(char[] c) {
        for (int i = 0; i < c.length; i++) {
            c[i] = (char) ('0' + i);
        }
    }

    static void signs(char[] c) {
        for (int i = 0; i < c.length; i++) {
            c[i] = (char) ('+' + i);
            c[i] = (char) (i + '-');
        }
    }

    static void rounded(int[] a) {
        for (int i = 0; i < a.length; i++) {
            a[i] = (int) (i + 0.5);
            a[i] = (int) (1.5f + i);
        }
    }
}
