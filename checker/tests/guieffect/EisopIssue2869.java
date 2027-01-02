// The effect of the method that a method reference refers to is checked against the effect of the
// functional interface method, as for a lambda expression that calls the method.

import org.checkerframework.checker.guieffect.qual.AlwaysSafe;
import org.checkerframework.checker.guieffect.qual.PolyUI;
import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.SafeEffect;
import org.checkerframework.checker.guieffect.qual.UI;
import org.checkerframework.checker.guieffect.qual.UIEffect;
import org.checkerframework.checker.guieffect.qual.UIType;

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

        @PolyUIEffect
        void polyThis() {
            // :: error: (call.invalid.ui)
            SafeTask c = this::m;
            // :: error: (call.invalid.ui)
            SafeTask d = () -> this.m();
            @PolyUI PolyTask ok = this::m;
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

    @PolyUIType
    static class SubP extends P {
        @PolyUIEffect
        void viaSuper() {
            // :: error: (call.invalid.ui)
            SafeTask c = super::m;
            @PolyUI PolyTask ok = super::m;
        }
    }

    @PolyUIType
    interface PolyOnUI {
        @PolyUIEffect
        void run(@UI P p);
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

    @UIType
    static class U {}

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

    // An annotation written before the return type is part of the target type.
    @SafeEffect
    @UI Runnable giveUI(Q q) {
        return q::ui;
    }

    @SafeEffect
    @UI Runnable giveUILambda(Q q) {
        return () -> q.ui();
    }

    @SafeEffect
    void takeUI(@UI Runnable r) {}

    // :: error: (call.invalid.ui)
    Runnable field = Q::sui;

    @UI Runnable uiField = Q::sui;

    @UIEffect
    void otherContexts(Q q, boolean b) {
        // :: error: (call.invalid.ui)
        Object c1 = (Runnable) q::ui;
        @UI Object c2 = (@UI Runnable) q::ui;
        // :: error: (call.invalid.ui)
        Runnable c3 = b ? q::ui : q::safe;
        // :: error: (call.invalid.ui)
        Runnable c4 = b ? q::safe : Q::sui;
        @UI Runnable c5 = b ? q::ui : Q::sui;
        takeUI(q::ui);
    }

    // A polymorphic functional interface method is safe unless the functional interface type is
    // @UI or @PolyUI.
    @UIEffect
    void polyFunction() {
        // :: error: (call.invalid.ui)
        PolyOnUI o1 = P::m;
        // :: error: (assignment.type.incompatible)
        PolyOnUI o2 = p -> p.m();
        @UI PolyOnUI o3 = P::m;
        @UI PolyOnUI o4 = p -> p.m();
    }

    // The effect of a constructor is not checked at an object creation, so it is not checked for a
    // constructor reference either.
    @SafeEffect
    void constructors() {
        SafeMake m1 = Q::new;
        SafeMake m2 = () -> new Q();
        SafeMake m3 = U::new;
        SafeMake m4 = () -> new U();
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
        SafeOnUI o4 = p -> p.m();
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
