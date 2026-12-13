// The explicit type arguments of a constructor reference are checked against the bounds of the
// type parameters with polymorphic qualifiers resolved by the annotations written on the
// constructed type, as for a new expression: an unannotated use of a class with a qualifier
// parameter in a bound is @PolyTainted.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.HasQualifierParameter;

@HasQualifierParameter(Tainted.class)
public class ConstructorRefPolyBound {
    <U extends ConstructorRefPolyBound> ConstructorRefPolyBound() {}

    <U extends ConstructorRefPolyBound> ConstructorRefPolyBound(U value) {}

    interface TaintedFactory {
        @Tainted ConstructorRefPolyBound make();
    }

    interface UntaintedFactory {
        @Untainted ConstructorRefPolyBound make();
    }

    interface TaintedFactoryWithArgument {
        @Tainted ConstructorRefPolyBound make(@Tainted ConstructorRefPolyBound value);
    }

    void references() {
        TaintedFactory tt = @Tainted ConstructorRefPolyBound::<@Tainted ConstructorRefPolyBound>new;
        UntaintedFactory uu =
                @Untainted ConstructorRefPolyBound::<@Untainted ConstructorRefPolyBound>new;
        TaintedFactory tu =
                // :: error: (type.argument.type.incompatible)
                @Tainted ConstructorRefPolyBound::<@Untainted ConstructorRefPolyBound>new;
        UntaintedFactory ut =
                // :: error: (type.argument.type.incompatible)
                @Untainted ConstructorRefPolyBound::<@Tainted ConstructorRefPolyBound>new;
    }

    void ordinary() {
        @Tainted ConstructorRefPolyBound tt =
                new <@Tainted ConstructorRefPolyBound>@Tainted ConstructorRefPolyBound();
        @Untainted ConstructorRefPolyBound uu =
                new <@Untainted ConstructorRefPolyBound>@Untainted ConstructorRefPolyBound();
        @Tainted ConstructorRefPolyBound tu =
                // :: error: (type.argument.type.incompatible)
                new <@Untainted ConstructorRefPolyBound>@Tainted ConstructorRefPolyBound();
        @Untainted ConstructorRefPolyBound ut =
                // :: error: (type.argument.type.incompatible)
                new <@Tainted ConstructorRefPolyBound>@Untainted ConstructorRefPolyBound();
    }

    void withArgument() {
        TaintedFactoryWithArgument factory =
                @Tainted ConstructorRefPolyBound::<@Tainted ConstructorRefPolyBound>new;
    }
}
