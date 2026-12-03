// @below-java21-jdk-skip-test

// A generic method invocation in a guard is not a result expression of the switch expression.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

public class EisopIssue2395Guard {

    static <T> T id(T t) {
        return t;
    }

    static <T> @Nullable T orNull(T t) {
        return null;
    }

    void guard(Object o) {
        List<@Nullable String> l =
                id(
                        switch (o) {
                            // :: error: (dereference.of.nullable)
                            case String s when orNull(s).isEmpty() -> new ArrayList<>();
                            case String s when id(s).isEmpty() -> new ArrayList<>();
                            default -> new ArrayList<>();
                        });
        l.add(null);
    }
}
