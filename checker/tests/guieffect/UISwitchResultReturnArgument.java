// @below-java17-jdk-skip-test

// An anonymous inner class that is inferred to be @UI, as a result expression of a switch
// expression that is returned or passed as an argument, makes the switch expression @UI.

import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.UIEffect;

public class UISwitchResultReturnArgument {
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

    PolyIface returned(int k, Element e) {
        // :: error: (return.type.incompatible)
        return switch (k) {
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

    void argument(int k, Element e) {
        take(
                // :: error: (argument.type.incompatible)
                switch (k) {
                    case 1 ->
                            new PolyIface() {
                                @Override
                                public void doStuff() {
                                    e.dangerous();
                                }
                            };
                    default -> safe();
                });
    }
}
