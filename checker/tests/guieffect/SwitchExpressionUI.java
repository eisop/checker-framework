// @below-java17-jdk-skip-test

// A switch expression is @UI if one of its result expressions is, as for a conditional
// expression.

import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.UIEffect;

public class SwitchExpressionUI {
    @PolyUIType
    public static interface PolyIface {
        @PolyUIEffect
        void doStuff();
    }

    static class Element {
        @UIEffect
        void dangerous() {}
    }

    void switchExpression(int k, Element e) {
        PolyIface p =
                // :: error: (assignment.type.incompatible)
                (switch (k) {
                    case 1 ->
                            new PolyIface() { // Anonymous inner class inference for @UI
                                @Override
                                public void doStuff() {
                                    e.dangerous();
                                }
                            };
                    default ->
                            new PolyIface() {
                                @Override
                                public void doStuff() {}
                            };
                });
    }

    void safeSwitchExpression(int k) {
        PolyIface p =
                (switch (k) {
                    case 1 ->
                            new PolyIface() {
                                @Override
                                public void doStuff() {}
                            };
                    default ->
                            new PolyIface() {
                                @Override
                                public void doStuff() {}
                            };
                });
    }

    void conditionalExpression(boolean c, Element e) {
        PolyIface p =
                // :: error: (assignment.type.incompatible)
                (c
                        ? new PolyIface() { // Anonymous inner class inference for @UI
                            @Override
                            public void doStuff() {
                                e.dangerous();
                            }
                        }
                        : new PolyIface() {
                            @Override
                            public void doStuff() {}
                        });
    }
}
