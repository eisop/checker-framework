// @below-java21-jdk-skip-test

// None of the WPI formats supports the new Java 21 languages features, so skip inference until they
// do.
// @infer-jaifs-skip-test
// @infer-ajava-skip-test
// @infer-stubs-skip-test

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings("all") // Just check for crashes.
public class EisopIssue2395Guard {

    static <T> T id(T t) {
        return t;
    }

    static <B extends Comparable<B>> B comparable(B b) {
        return b;
    }

    Object guardInArgument(Object o) {
        return id(
                switch (o) {
                    case String s when comparable(s.isEmpty()) -> new ArrayList<>();
                    default -> new ArrayList<String>();
                });
    }

    List<String> guardInAssignment(Object o) {
        List<String> l =
                switch (o) {
                    case String s when comparable(s.isEmpty()) -> new ArrayList<>();
                    default -> new ArrayList<>();
                };
        return l;
    }
}
