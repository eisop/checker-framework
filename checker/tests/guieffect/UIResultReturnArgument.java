// An anonymous inner class that is inferred to be @UI, as a result expression of a conditional
// expression that is returned or passed as an argument, makes the conditional expression @UI.

import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.UIEffect;

public class UIResultReturnArgument {
    @PolyUIType
    public static interface PolyIface {
        @PolyUIEffect
        void doStuff();
    }

    static class Element {
        @UIEffect
        void dangerous() {}
    }

    static PolyIface safe() {
        return new PolyIface() {
            @Override
            public void doStuff() {}
        };
    }

    void take(PolyIface p) {}

    PolyIface returned(boolean c, Element e) {
        return c
                // :: error: (return.type.incompatible)
                ? new PolyIface() {
                    @Override
                    public void doStuff() {
                        e.dangerous();
                    }
                }
                : safe();
    }

    PolyIface returnedParenthesized(Element e) {
        // :: error: (return.type.incompatible)
        return (new PolyIface() {
            @Override
            public void doStuff() {
                e.dangerous();
            }
        });
    }

    void argument(boolean c, Element e) {
        take(
                c
                        // :: error: (argument.type.incompatible)
                        ? new PolyIface() {
                            @Override
                            public void doStuff() {
                                e.dangerous();
                            }
                        }
                        : safe());
    }

    PolyIface returnedSafe(boolean c) {
        return c
                ? new PolyIface() {
                    @Override
                    public void doStuff() {}
                }
                : safe();
    }
}
