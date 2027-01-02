// @below-java21-jdk-skip-test

// A pattern variable has the initialization qualifier of its record component.

import org.checkerframework.checker.initialization.qual.Initialized;
import org.checkerframework.checker.initialization.qual.UnknownInitialization;

public class RecordPatternInitialization {
    record Holder(@UnknownInitialization(Object.class) RecordPatternInitialization r) {}

    Object f = new Object();

    static void varType(Object o) {
        if (o instanceof Holder(var r)) {
            // :: error: (assignment.type.incompatible)
            @Initialized RecordPatternInitialization initialized = r;
            // :: error: (dereference.of.nullable)
            r.f.toString();
        }
    }

    static void explicitType(Object o) {
        if (o instanceof Holder(RecordPatternInitialization r)) {
            // :: error: (dereference.of.nullable)
            r.f.toString();
        }
    }

    static void inSwitch(Object o) {
        switch (o) {
            // :: error: (dereference.of.nullable)
            case Holder(var r) -> r.f.toString();
            default -> {}
        }
    }
}
