// @below-java21-jdk-skip-test

// None of the WPI formats supports the new Java 21 languages features, so skip inference until they
// do.
// @infer-jaifs-skip-test
// @infer-ajava-skip-test
// @infer-stubs-skip-test

// The selector of a switch can have the null type.

class EisopIssue3171 {
    int literal() {
        return switch (null) {
            case null -> 0;
            default -> 1;
        };
    }

    int parenthesized() {
        return switch ((null)) {
            case null, default -> 0;
        };
    }

    int conditional(boolean b) {
        return switch (b ? null : null) {
            case null -> 0;
            default -> 1;
        };
    }

    int nested(int i) {
        return switch (switch (i) {
            default -> null;
        }) {
            case null -> 0;
            default -> 1;
        };
    }

    void statement() {
        switch (null) {
            case null -> {}
            default -> {}
        }
    }
}
