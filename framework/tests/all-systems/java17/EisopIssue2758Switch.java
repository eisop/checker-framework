// @below-java17-jdk-skip-test

// A generic method invocation with an argument and a lambda or method reference as result
// expressions of a switch expression that is itself an argument of a generic method invocation.

import java.util.function.Supplier;

class EisopIssue2758Switch {
    static <T> T id(T t) {
        return t;
    }

    static String str() {
        return "a";
    }

    Supplier<String> results(int i, Supplier<String> s) {
        return id(
                switch (i) {
                    case 0 -> id(s);
                    case 1 -> EisopIssue2758Switch::str;
                    default -> () -> "a";
                });
    }

    Supplier<String> yields(int i, Supplier<String> s) {
        return id(
                switch (i) {
                    case 0:
                        yield () -> "a";
                    default:
                        yield id(s);
                });
    }

    Supplier<String> inConditional(int i, Supplier<String> s) {
        return id(
                i > 5
                        ? switch (i) {
                            case 6 -> id(s);
                            default -> () -> "a";
                        }
                        : () -> "b");
    }
}
