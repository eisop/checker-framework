// @below-java17-jdk-skip-test

// A generic method invocation and a lambda as result expressions of a switch expression that is an
// argument whose parameter type is an inference variable.

class EisopIssue2396Switch {
    interface Opt<T> {
        boolean isPresent();
    }

    interface BR<T> {
        Opt<T> getValue();

        static <R> BR<R> unsatisfied() {
            throw new Error();
        }
    }

    static <K> K just(K k) {
        return k;
    }

    static <T> BR<T> results(Opt<T> body, int i) {
        return just(
                switch (i) {
                    case 0 -> () -> body;
                    case 1 -> BR.unsatisfied();
                    default -> (i > 5 ? BR.unsatisfied() : () -> body);
                });
    }

    static <T> BR<T> yields(Opt<T> body, int i) {
        return just(
                switch (i) {
                    case 0:
                        yield () -> body;
                    default:
                        yield BR.unsatisfied();
                });
    }
}
