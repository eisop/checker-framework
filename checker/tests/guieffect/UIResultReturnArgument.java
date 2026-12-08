// An anonymous inner class that is inferred to be @UI, as a result expression of a conditional
// expression that is returned or passed as an argument, makes the conditional expression @UI.
// The argument of a constructor or of a variable-arity method, and the body of an expression
// lambda, are rechecked as well.

import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.UIEffect;

import java.util.function.Supplier;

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

    void takeAll(PolyIface... ps) {}

    static class Holder {
        Holder(PolyIface p) {}
    }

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

    void constructorArgument(boolean c, Element e) {
        new Holder(
                // :: error: (argument.type.incompatible)
                new PolyIface() {
                    @Override
                    public void doStuff() {
                        e.dangerous();
                    }
                });
        new Holder(
                c
                        // :: error: (argument.type.incompatible)
                        ? new PolyIface() {
                            @Override
                            public void doStuff() {
                                e.dangerous();
                            }
                        }
                        : safe());
        new Holder(
                new PolyIface() {
                    @Override
                    public void doStuff() {}
                });
    }

    void varargsArgument(boolean c, Element e) {
        takeAll(
                safe(),
                // :: error: (argument.type.incompatible)
                new PolyIface() {
                    @Override
                    public void doStuff() {
                        e.dangerous();
                    }
                });
        takeAll(
                safe(),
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

    void expressionLambda(boolean c, Element e) {
        Supplier<PolyIface> s =
                () ->
                        // :: error: (return.type.incompatible)
                        new PolyIface() {
                            @Override
                            public void doStuff() {
                                e.dangerous();
                            }
                        };
        Supplier<PolyIface> t =
                () ->
                        c
                                // :: error: (return.type.incompatible)
                                ? new PolyIface() {
                                    @Override
                                    public void doStuff() {
                                        e.dangerous();
                                    }
                                }
                                : safe();
        // The function type returns void, so the body is not returned.
        Runnable r =
                () ->
                        new PolyIface() {
                            @Override
                            public void doStuff() {
                                e.dangerous();
                            }
                        };
    }
}
