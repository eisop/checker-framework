// The effect of the method that a method reference refers to is checked against the effect of the
// functional interface method, as for a lambda expression that calls the method.

import org.checkerframework.checker.guieffect.qual.AlwaysSafe;
import org.checkerframework.checker.guieffect.qual.PolyUI;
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

        // A polymorphic effect that a polymorphic receiver does not instantiate is not safe.
        @SafeEffect
        void safeThis() {
            // :: error: (call.invalid.ui)
            SafeTask c = this::m;
        }

        void polyParam(@PolyUI P pp) {
            // :: error: (call.invalid.ui)
            SafeTask c = pp::m;
            // :: error: (call.invalid.ui)
            SafeOnPoly e = P::m;
            @PolyUI PolyTask ok = pp::m;
            @UI PolyTask ui = pp::m;
        }
    }

    @PolyUIType
    interface PolyTask {
        @PolyUIEffect
        void run();
    }

    interface SafeOnPoly {
        @SafeEffect
        void run(@PolyUI P p);
    }

    @SafeEffect
    <T extends @UI P> void typeVariable(T t) {
        // :: error: (call.invalid.ui)
        SafeTask a = t::m;
    }

    static class Q {
        @UIEffect
        Q() {}

        @SafeEffect
        Q(String s) {}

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

    interface SafeOnUI {
        @SafeEffect
        void run(@UI P p);
    }

    interface UIOnUI {
        @UIEffect
        void run(@UI P p);
    }

    interface SafeOnSafe {
        @SafeEffect
        void run(@AlwaysSafe P p);
    }

    interface SafeMake {
        @SafeEffect
        Object make();
    }

    static class R extends Q {
        @SafeEffect
        R() {
            super("");
        }

        @SafeEffect
        void viaSuper() {
            // :: error: (call.invalid.ui)
            Runnable r = super::ui;
        }
    }

    @SafeEffect
    void take(Runnable r) {}

    @SafeEffect
    Runnable give(Q q) {
        // :: error: (call.invalid.ui)
        return q::ui;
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
        // An unbound method reference instantiates a polymorphic effect by its receiver parameter.
        // :: error: (call.invalid.ui)
        SafeOnUI o1 = P::m;
        // :: error: (call.invalid.ui)
        SafeMake m1 = Q::new;
        // :: error: (call.invalid.ui)
        take(q::ui);
        Runnable r7;
        // :: error: (call.invalid.ui)
        r7 = q::ui;

        // Must remain accepted.
        @UI Runnable u3 = up::m;
        @UI Runnable u1 = q::ui;
        @UI Runnable u2 = Q::sui;
        Runnable r4 = q::safe;
        UITask t1 = q::ui;
        SafeTask s3 = q::safe;
        SafeTask s4 = sp::m;
        Runnable r5 = sp::m;
        UIOnUI o2 = P::m;
        SafeOnSafe o3 = P::m;
        @UI Runnable u4;
        u4 = q::ui;
    }
}
