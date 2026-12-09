import org.checkerframework.checker.nullness.qual.NonNull;

// A parenthesized literal is treated like the plain literal.
public class ParenthesizedLiteral {
    void systemProperties() {
        @NonNull String a = System.getProperty("java.version");
        @NonNull String b = System.getProperty(("os.name"));
        // :: error: (assignment.type.incompatible)
        @NonNull String c = System.getProperty(("not.a.predefined.property"));
        System.clearProperty("not.a.predefined.property");
        System.clearProperty(("not.a.predefined.property"));
        // :: error: (clear.system.property)
        System.clearProperty(("java.version"));
    }

    void redundantTests(Object o) {
        // :: warning: (nulltest.redundant)
        if (o == null) {}
        // :: warning: (nulltest.redundant)
        if (o == (null)) {}
        // :: warning: (nulltest.redundant)
        if ((null) != o) {}
        // :: warning: (nulltest.redundant)
        if ((o) != ((null))) {}
    }

    void zeroLengthArrays(int n) {
        Object[] a = new Object[0];
        Object[] b = new Object[(0)];
        Object[][] c = new Object[(0)][((0))];
        // :: error: (new.array.type.invalid)
        Object[] d = new Object[(1)];
        // :: error: (new.array.type.invalid)
        Object[] e = new Object[(n)];
    }
}
