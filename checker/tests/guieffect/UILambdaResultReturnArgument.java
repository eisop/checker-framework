// A lambda that is inferred to be @UI is rechecked where it is assigned, passed, or returned, also
// if its own body is a new expression or a conditional expression, and if it is the body of an
// expression lambda. Each argument that is inferred to be @UI is reported once, also if it has
// several result expressions that are inferred to be @UI.

import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.UIEffect;

import java.util.function.Supplier;

public class UILambdaResultReturnArgument {
    @PolyUIType
    public static interface PolyIface {
        @PolyUIEffect
        void doStuff();
    }

    @PolyUIType
    public static interface PolySup {
        @PolyUIEffect
        Object get();
    }

    static class Element {
        @UIEffect
        int dint() {
            return 1;
        }

        @UIEffect
        void dangerous() {}
    }

    static class Box {
        Box(int i) {}

        Box() {}
    }

    void takeSup(PolySup p) {}

    void take2(PolyIface p, PolyIface q) {}

    enum E {
        // :: error: (argument.type.incompatible)
        A(() -> new Element().dangerous());

        E(PolyIface p) {}
    }

    void lambdaWithNewBody(Element e) {
        // :: error: (assignment.type.incompatible)
        PolySup s = () -> new Box(e.dint());
        // :: error: (argument.type.incompatible)
        takeSup(() -> new Box(e.dint()));
        // :: error: (assignment.type.incompatible)
        PolySup t = () -> e.dint() > 0 ? new Box() : null;
    }

    void nestedExpressionLambda(Element e) {
        // :: error: (return.type.incompatible)
        Supplier<PolyIface> s = () -> () -> e.dangerous();
    }

    void twoArguments(Element e) {
        // :: error: (argument.type.incompatible) :: error: (argument.type.incompatible)
        take2(() -> e.dangerous(), () -> e.dangerous());
    }

    void twoResults(boolean c, Element e) {
        // :: error: (argument.type.incompatible)
        take2(c ? () -> e.dangerous() : () -> e.dangerous(), () -> {});
        // :: error: (assignment.type.incompatible)
        PolyIface p = c ? () -> e.dangerous() : () -> e.dangerous();
    }

    void initializerBlock(Element e) {
        Object o =
                new Object() {
                    {
                        new PolyIface() {
                            @Override
                            public void doStuff() {
                                e.dangerous();
                            }
                        };
                    }
                };
    }
}
