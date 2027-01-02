// @below-java17-jdk-skip-test

// The value of a switch expression whose results are all null is null.

class EisopIssue3167Nullness {
    void test(int i) {
        String s =
                (String)
                        switch (i) {
                            default -> null;
                        };
        // :: error: (dereference.of.nullable)
        s.length();
        var v =
                "a".equals("b")
                        ? "c"
                        : switch (i) {
                            default -> null;
                        };
        // :: error: (dereference.of.nullable)
        v.length();
    }

    String concatenation(String s, int i) {
        String t =
                s
                        + switch (i) {
                            case 1 -> null;
                            default -> null;
                        };
        t +=
                switch (i) {
                    default:
                        yield null;
                };
        return t;
    }
}
