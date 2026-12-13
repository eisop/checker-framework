// The annotation written on the constructed type of a constructor reference instantiates the
// polymorphic qualifiers of the constructor also for type argument inference, here on its thrown
// type, whose qualifier is invariant because the exception class has a qualifier parameter.

import org.checkerframework.checker.tainting.qual.PolyTainted;
import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.HasQualifierParameter;

@HasQualifierParameter(Tainted.class)
public class ConstructorRefPolyInference {
    @HasQualifierParameter(Tainted.class)
    static class E extends Exception {
        @Tainted E() {}
    }

    <U extends ConstructorRefPolyInference> ConstructorRefPolyInference() throws @PolyTainted E {}

    interface Factory<X extends @Tainted E> {
        @Tainted ConstructorRefPolyInference make() throws X;
    }

    interface BadFactory<X extends @Untainted E> {
        @Tainted ConstructorRefPolyInference make() throws X;
    }

    static <X extends @Tainted E> void take(Factory<X> factory) {}

    static <X extends @Untainted E> void bad(BadFactory<X> factory) {}

    static void test() {
        Factory<@Tainted E> direct =
                @Tainted ConstructorRefPolyInference::<@Tainted ConstructorRefPolyInference>new;
        take(@Tainted ConstructorRefPolyInference::<@Tainted ConstructorRefPolyInference>new);
        // :: error: (type.arguments.not.inferred)
        bad(@Tainted ConstructorRefPolyInference::<@Tainted ConstructorRefPolyInference>new);
    }
}
