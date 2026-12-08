// Parentheses around an array, an index, or an argument do not prevent a dependent type from
// applying.

import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.SameLen;

public class ParenthesizedExpression {
    int[] fa = new int[1];

    static void use(int[] a, @IndexFor("#1") int i) {}

    static void same(int[] a, int @SameLen("#1") [] b) {}

    void access(int[] a, @IndexFor("#1") int i) {
        int x = (a)[i];
    }

    void loop(int[] a) {
        for (int i = 0; i < (a).length; i++) {
            (a)[i] = 1;
        }
    }

    void argument(int[] a, @IndexFor("#1") int i) {
        use((a), i);
    }

    void sameLen(int[] a) {
        int[] c = a;
        same((a), c);
    }

    void field(@IndexFor("this.fa") int i) {
        int x = (this).fa[i];
        int y = (fa)[i];
    }
}
