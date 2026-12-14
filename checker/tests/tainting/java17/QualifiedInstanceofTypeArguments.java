// @below-java16-jdk-skip-test

// A qualified type in instanceof is validated with its enclosing type arguments. An instanceof
// with a type that is not reifiable needs Java 16.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

public class QualifiedInstanceofTypeArguments {
    static class G<T extends @Untainted Object> {
        class In {}
    }

    void test(G<@Untainted String>.In in) {
        // :: error: (type.argument.type.incompatible)
        boolean invalid = in instanceof G<@Tainted String>.In;

        boolean valid = in instanceof G<@Untainted String>.In;
    }
}
