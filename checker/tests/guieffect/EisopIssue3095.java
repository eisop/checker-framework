// A lambda that is inferred to be @UI is rechecked against the assignment that it is the value of,
// but not against an assignment that only contains it.

import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.UI;
import org.checkerframework.checker.guieffect.qual.UIEffect;

class EisopIssue3095 {
    @PolyUIType
    interface PolyRunnable {
        @PolyUIEffect
        void run();
    }

    // The scan for an enclosing assignment stops in an initializer block of an enum.
    enum InitializerBlock {
        A;

        static {
            if (((Runnable) () -> safeMethod()) != null) {}
            if (((PolyRunnable) () -> uiMethod()) != null) {}
        }
    }

    @UIEffect
    static void uiMethod() {}

    static void safeMethod() {}

    static PolyRunnable[] array = new PolyRunnable[1];

    static int index(@UI PolyRunnable r) {
        return 0;
    }

    void conditional() {
        PolyRunnable r =
                (((PolyRunnable) () -> uiMethod()) != null)
                        // :: error: (assignment.type.incompatible)
                        ? (() -> uiMethod())
                        : (() -> {});
    }

    void leftHandSide() {
        // :: error: (assignment.type.incompatible)
        array[index(() -> uiMethod())] = () -> uiMethod();
    }

    void onlyCondition() {
        PolyRunnable r = (((PolyRunnable) () -> uiMethod()) != null) ? (() -> {}) : (() -> {});
    }

    void parenthesized() {
        // :: error: (assignment.type.incompatible)
        PolyRunnable r = ((() -> uiMethod()));
    }

    void nestedLambda() {
        PolyRunnable r =
                () -> {
                    @UI PolyRunnable inner = () -> uiMethod();
                };
    }
}
