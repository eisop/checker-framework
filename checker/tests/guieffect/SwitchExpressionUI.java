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

    @PolyUIType
    @FunctionalInterface
    public static interface PolyFun {
        @PolyUIEffect
        void run();
    }

    static PolyIface safe() {
        return new PolyIface() {
            @Override
            public void doStuff() {}
        };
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

    void unparenthesized(int k, Element e) {
        PolyIface p =
                // :: error: (assignment.type.incompatible)
                switch (k) {
                    case 1 ->
                            new PolyIface() {
                                @Override
                                public void doStuff() {
                                    e.dangerous();
                                }
                            };
                    default -> safe();
                };
    }

    void yieldBlock(int k, Element e) {
        PolyIface p =
                // :: error: (assignment.type.incompatible)
                switch (k) {
                    case 1 -> {
                        yield new PolyIface() {
                            @Override
                            public void doStuff() {
                                e.dangerous();
                            }
                        };
                    }
                    default -> safe();
                };
    }

    void nestedInConditional(boolean c, int k, Element e) {
        PolyIface p =
                c
                        // :: error: (assignment.type.incompatible)
                        ? safe()
                        : switch (k) {
                            case 1 ->
                                    new PolyIface() {
                                        @Override
                                        public void doStuff() {
                                            e.dangerous();
                                        }
                                    };
                            default -> safe();
                        };
    }

    void lambda(int k, Element e) {
        PolyFun p =
                // :: error: (assignment.type.incompatible)
                switch (k) {
                    case 1 -> () -> e.dangerous();
                    default -> () -> {};
                };
    }
}
