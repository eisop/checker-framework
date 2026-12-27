// The upper bound of a captured type variable is the greatest lower bound of the bound of the
// wildcard and the bound of the type parameter.

import org.checkerframework.checker.units.qual.Length;
import org.checkerframework.checker.units.qual.UnknownUnits;
import org.checkerframework.checker.units.qual.km;
import org.checkerframework.checker.units.qual.m;
import org.checkerframework.checker.units.qual.s;

public class EisopIssue3179 {

    interface BoxTop<T extends @UnknownUnits Number> {
        T get();
    }

    interface BoxLength<T extends @Length Number> {
        T get();
    }

    interface BoxMeter<T extends @m Number> {
        T get();
    }

    static void meter(@m Number n) {}

    static void kilometer(@km Number n) {}

    static void second(@s Number n) {}

    static void wildcardBelowParameter(
            BoxTop<? extends @m Integer> b, BoxLength<? extends @m Integer> c) {
        meter(b.get());
        meter(c.get());
        // :: error: (argument.type.incompatible)
        second(b.get());
        // :: error: (argument.type.incompatible)
        second(c.get());
        // :: error: (argument.type.incompatible)
        kilometer(b.get());
    }

    static void parameterBelowWildcard(BoxMeter<? extends @UnknownUnits Number> b) {
        meter(b.get());
        // :: error: (argument.type.incompatible)
        second(b.get());
    }

    static void same(BoxMeter<? extends @m Integer> b) {
        meter(b.get());
        // :: error: (argument.type.incompatible)
        second(b.get());
    }

    static void prefix(BoxTop<? extends @km Integer> b) {
        kilometer(b.get());
        // :: error: (argument.type.incompatible)
        meter(b.get());
        // :: error: (argument.type.incompatible)
        second(b.get());
    }

    static void unbounded(BoxMeter<?> b) {
        meter(b.get());
        // :: error: (argument.type.incompatible)
        second(b.get());
    }
}
