// @below-java17-jdk-skip-test

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@SuppressWarnings("all") // Just check for crashes.
public class EisopIssue2395 {

    static <T> T id(T t) {
        return t;
    }

    static <E> List<E> list() {
        return new ArrayList<>();
    }

    static <E> List<E> listOf(E e) {
        return new ArrayList<>();
    }

    static <B extends Comparable<B>> B comparable(B b) {
        return b;
    }

    Object arrowDiamond(int k) {
        return id(
                switch (k) {
                    default -> new ArrayList<>();
                });
    }

    Object arrowGenericMethod(int k) {
        return id(
                switch (k) {
                    case 1 -> list();
                    case 2 -> listOf("a");
                    default -> new ArrayList<String>();
                });
    }

    Object yieldInBlock(int k) {
        return id(
                switch (k) {
                    case 1 -> {
                        yield new ArrayList<>();
                    }
                    default -> {
                        if (k > 2) {
                            yield new ArrayList<>();
                        } else {
                            yield list();
                        }
                    }
                });
    }

    Object yieldInStatementGroup(int k) {
        return id(
                switch (k) {
                    case 1:
                        yield new ArrayList<>();
                    default:
                        yield list();
                });
    }

    Object yieldInSwitchStatement(int k) {
        return id(
                switch (k) {
                    default -> {
                        switch (k) {
                            case 1:
                                yield new ArrayList<>();
                            default:
                                yield list();
                        }
                    }
                });
    }

    Supplier<String> yieldLambdaInSwitchStatement(int k) {
        Supplier<String> s =
                switch (k) {
                    default -> {
                        switch (k) {
                            case 1:
                                yield () -> "a";
                            default:
                                yield this::toString;
                        }
                    }
                };
        return s;
    }

    Supplier<String> lambdas(int k) {
        return id(
                switch (k) {
                    case 1 -> () -> "a";
                    default -> {
                        yield this::toString;
                    }
                });
    }

    List<String> withTarget(int k) {
        return id(
                switch (k) {
                    case 1 -> new ArrayList<>();
                    default -> list();
                });
    }

    Object inConditional(int k, boolean b) {
        return id(
                b
                        ? switch (k) {
                            default -> new ArrayList<>();
                        }
                        : list());
    }

    Object conditionalInSwitch(int k, boolean b) {
        return id(
                switch (k) {
                    case 1 -> b ? new ArrayList<>() : list();
                    default -> {
                        yield b ? list() : new ArrayList<>();
                    }
                });
    }

    Object nestedSwitch(int k) {
        return id(
                switch (k) {
                    case 1 ->
                            switch (k) {
                                default -> new ArrayList<>();
                            };
                    default -> {
                        yield switch (k) {
                            default:
                                yield list();
                        };
                    }
                });
    }

    Object constructorArgument(int k) {
        return new ArrayList<>(
                switch (k) {
                    default -> new ArrayList<>();
                });
    }

    Object selector(int k) {
        return id(
                switch (comparable(k)) {
                    default -> (new ArrayList<>());
                });
    }

    Supplier<List<String>> constructorReference(int k) {
        return id(
                switch (k) {
                    case 1 -> ArrayList::new;
                    default -> {
                        yield ArrayList::new;
                    }
                });
    }

    Supplier<List<String>> constructorReferenceConditional(boolean b) {
        return id(b ? ArrayList::new : (ArrayList::new));
    }
}
