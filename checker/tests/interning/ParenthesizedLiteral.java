// A parenthesized literal or operand is treated like the plain one in the heuristics that suppress
// warnings about reference equality.
public class ParenthesizedLiteral implements Comparable<ParenthesizedLiteral> {

    boolean equalsWithNullTest(Object a, Object b) {
        return a == b || (a != null && a.equals(b));
    }

    boolean equalsWithParenthesizedNullTest(Object a, Object b) {
        return a == b || (a != (null) && a.equals(b));
    }

    boolean equalsWithParenthesizedNullTestFlipped(Object a, Object b) {
        return a == b || ((null) != a && a.equals(b));
    }

    boolean equalsWithConditional(Object a, Object b) {
        return a == b || (a != null ? a.equals(b) : false);
    }

    boolean equalsWithParenthesizedConditional(Object a, Object b) {
        return a == b || (a != (null) ? a.equals(b) : (false));
    }

    boolean notTheEqualsPattern(Object a, Object b) {
        // :: error: (not.interned)
        return a == b || (a != (null) ? a.equals(b) : (true));
    }

    // A comparison with null is not a reference equality test that needs interned operands.
    void nullComparison(Object o) {
        if (o == null) {}
        if (o == (null)) {}
        if ((null) == o) {}
        if (o != ((null))) {}
        if (((null)) != o) {}
    }

    void notNullComparison(Object o, Object p) {
        // :: error: (not.interned)
        if (o == (p)) {}
        // :: error: (not.interned)
        if (((p)) != o) {}
    }

    boolean compareToZero(ParenthesizedLiteral a, ParenthesizedLiteral b) {
        return a == b || a.compareTo(b) == 0;
    }

    boolean compareToParenthesizedZero(ParenthesizedLiteral a, ParenthesizedLiteral b) {
        return a == b || a.compareTo(b) == (0);
    }

    boolean compareToParenthesizedComparison(ParenthesizedLiteral a, ParenthesizedLiteral b) {
        return a == b || (a.compareTo(b) == 0);
    }

    boolean compareToParenthesizedEquality(ParenthesizedLiteral a, ParenthesizedLiteral b) {
        return (a == b) || a.compareTo(b) == 0;
    }

    boolean compareToParenthesizedOperands(ParenthesizedLiteral a, ParenthesizedLiteral b) {
        return ((a) == (b)) || ((a).compareTo((b)) == ((0)));
    }

    boolean compareToParenthesizedOtherArgument(
            ParenthesizedLiteral a, ParenthesizedLiteral b, ParenthesizedLiteral c) {
        // :: error: (not.interned)
        return (a == b) || ((a).compareTo((c)) == 0);
    }

    boolean compareToParenthesizedNotZero(ParenthesizedLiteral a, ParenthesizedLiteral b) {
        // :: error: (not.interned)
        return (a == b) || (a.compareTo(b) == 1);
    }

    boolean compareToParenthesizedOne(ParenthesizedLiteral a, ParenthesizedLiteral b) {
        // :: error: (not.interned)
        return a == b || a.compareTo(b) == (1);
    }

    @Override
    public int compareTo(ParenthesizedLiteral o) {
        if (this == o) {
            return (0);
        }
        return 1;
    }

    static class ReturnsOne implements Comparable<ReturnsOne> {
        @Override
        public int compareTo(ReturnsOne o) {
            // :: error: (not.interned)
            if (this == o) {
                return (1);
            }
            return 0;
        }
    }
}
