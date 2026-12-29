// @below-java17-jdk-skip-test

// As EisopIssue3095.java, for a switch expression and for a record.

import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.UIEffect;

class EisopIssue3095Switch {
    @PolyUIType
    interface PolyRunnable {
        @PolyUIEffect
        void run();
    }

    @UIEffect
    static void uiMethod() {}

    void switchExpression(int x) {
        PolyRunnable r =
                // :: error: (assignment.type.incompatible)
                switch (x) {
                    case 1 -> {
                        if (((PolyRunnable) () -> uiMethod()) != null) {}
                        yield () -> uiMethod();
                    }
                    default -> () -> {};
                };
    }

    void onlyStatement(int x) {
        PolyRunnable r =
                switch (x) {
                    case 1 -> {
                        if (((PolyRunnable) () -> uiMethod()) != null) {}
                        yield () -> {};
                    }
                    default -> () -> {};
                };
    }
}

// The scan for an enclosing assignment stops in an initializer block of a top-level record.
record EisopIssue3095TopLevelRecord() {
    static {
        if (((EisopIssue3095Switch.PolyRunnable) () -> EisopIssue3095Switch.uiMethod()) != null) {}
    }
}
