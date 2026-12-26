// @below-java17-jdk-skip-test

// A standalone switch expression has the null type if all its results are null.

class EisopIssue3167 {
    boolean arrows(int i, boolean b) {
        return switch (i) {
                    case 1 -> b ? null : null;
                    default -> null;
                }
                == null;
    }

    boolean yields(int i) {
        return switch (i) {
                    case 1:
                        yield null;
                    default:
                        yield switch (i + 1) {
                            default -> (null);
                        };
                }
                == null;
    }
}
