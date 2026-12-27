// The upper bound of a captured type variable is the greatest lower bound of the bound of the
// wildcard and the bound of the type parameter.

import org.checkerframework.checker.fenum.qual.Fenum;
import org.checkerframework.checker.fenum.qual.FenumTop;

public class FenumGreatestLowerBound {

    interface Named {}

    interface Sub extends Named {}

    interface BoxA<T extends @Fenum("A") Named> {
        T get();
    }

    interface BoxTop<T extends @FenumTop Named> {
        T get();
    }

    static void useA(@Fenum("A") Named n) {}

    static void useB(@Fenum("B") Named n) {}

    static void parameterBelowWildcard(BoxA<? extends @FenumTop Named> b) {
        useA(b.get());
        // :: error: (argument.type.incompatible)
        useB(b.get());
    }

    static void wildcardBelowParameter(BoxTop<? extends @Fenum("A") Named> b) {
        useA(b.get());
        // :: error: (argument.type.incompatible)
        useB(b.get());
    }

    static void same(BoxA<? extends @Fenum("A") Named> b) {
        useA(b.get());
        // :: error: (argument.type.incompatible)
        useB(b.get());
    }

    static void sameForSubclass(BoxA<? extends @Fenum("A") Sub> b) {
        useA(b.get());
        // :: error: (argument.type.incompatible)
        useB(b.get());
    }

    static void unbounded(BoxA<?> b) {
        useA(b.get());
        // :: error: (argument.type.incompatible)
        useB(b.get());
    }
}
