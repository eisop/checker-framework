// The effect of the method that a method reference refers to is checked against the effect of the
// functional interface method, as for a lambda expression that calls the method.

import org.checkerframework.checker.guieffect.qual.AlwaysSafe;
import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.SafeEffect;
import org.checkerframework.checker.guieffect.qual.UI;
import org.checkerframework.checker.guieffect.qual.UIEffect;

public class EisopIssue2869 {
    @PolyUIType
    static class P {
        @PolyUIEffect
        void m() {}
    }

    static class Q {
        @UIEffect
        void ui() {}

        @SafeEffect
        void safe() {}

        @UIEffect
        static void sui() {}
    }

    interface SafeTask {
        @SafeEffect
        void run();
    }

    interface UITask {
        @UIEffect
        void run();
    }

    @UIEffect
    void uiContext(@UI P up, @AlwaysSafe P sp, Q q) {
        // Must be rejected: a @UIEffect method becomes a safe Runnable.
        // :: error: (assignment.type.incompatible)
        Runnable r1 = () -> q.ui();
        // :: error: (call.invalid.ui)
        Runnable r2 = q::ui;
        // :: error: (call.invalid.ui)
        Runnable r3 = Q::sui;
        // :: error: (call.invalid.ui)
        SafeTask s1 = q::ui;
        // :: error: (call.invalid.ui)
        SafeTask s2 = Q::sui;

        // :: error: (call.invalid.ui)
        Runnable r6 = up::m;

        // Must remain accepted.
        @UI Runnable u3 = up::m;
        @UI Runnable u1 = q::ui;
        @UI Runnable u2 = Q::sui;
        Runnable r4 = q::safe;
        UITask t1 = q::ui;
        SafeTask s3 = q::safe;
        SafeTask s4 = sp::m;
        Runnable r5 = sp::m;
    }
}
