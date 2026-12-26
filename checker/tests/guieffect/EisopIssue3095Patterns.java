// @below-java21-jdk-skip-test

// As EisopIssue3095.java, for the selector and a guard of a pattern-matching switch expression.

import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.UIEffect;

class EisopIssue3095Patterns {
    @PolyUIType
    interface PolyRunnable {
        @PolyUIEffect
        void run();
    }

    @UIEffect
    static void uiMethod() {}

    void guard(Object o) {
        PolyRunnable r =
                // :: error: (assignment.type.incompatible)
                switch (o) {
                    case Integer i when ((PolyRunnable) () -> uiMethod()) != null ->
                            () -> uiMethod();
                    default -> () -> {};
                };
    }

    void selector() {
        PolyRunnable r =
                // :: error: (assignment.type.incompatible)
                switch (new PolyRunnable() {
                    @Override
                    public void run() {
                        uiMethod();
                    }
                }) {
                    case PolyRunnable p -> () -> uiMethod();
                };
    }
}
