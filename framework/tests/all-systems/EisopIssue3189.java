// The Index Checker relates `'a' + i` to the length of the array, with the offset `-'a'`.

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
}
