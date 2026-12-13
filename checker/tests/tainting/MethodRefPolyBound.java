// The explicit type arguments of a method reference are checked against the bounds of the type
// parameters with polymorphic qualifiers resolved, as for an invocation: an unannotated use of a
// class with a qualifier parameter in a bound is @PolyTainted.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.HasQualifierParameter;

@HasQualifierParameter(Tainted.class)
public class MethodRefPolyBound {
    <U extends MethodRefPolyBound> void unused() {}

    <U extends MethodRefPolyBound> U identity(U value) {
        return value;
    }

    interface TaintedIdentity {
        @Tainted MethodRefPolyBound apply(@Tainted MethodRefPolyBound value);
    }

    interface TaintedReceiverAction {
        void accept(@Tainted MethodRefPolyBound receiver);
    }

    interface UntaintedReceiverAction {
        void accept(@Untainted MethodRefPolyBound receiver);
    }

    void test(@Tainted MethodRefPolyBound receiver) {
        Runnable viaReference = receiver::<@Tainted MethodRefPolyBound>unused;
        receiver.<@Tainted MethodRefPolyBound>unused();
        // :: error: (type.argument.type.incompatible)
        Runnable invalid = receiver::<@Untainted MethodRefPolyBound>unused;
        // :: error: (type.argument.type.incompatible)
        receiver.<@Untainted MethodRefPolyBound>unused();
    }

    void identityReference(@Tainted MethodRefPolyBound receiver) {
        TaintedIdentity f = receiver::<@Tainted MethodRefPolyBound>identity;
    }

    void unbound() {
        TaintedReceiverAction tainted = MethodRefPolyBound::<@Tainted MethodRefPolyBound>unused;
        UntaintedReceiverAction untainted =
                MethodRefPolyBound::<@Untainted MethodRefPolyBound>unused;
        // :: error: (type.argument.type.incompatible)
        UntaintedReceiverAction mismatch = MethodRefPolyBound::<@Tainted MethodRefPolyBound>unused;
    }
}
