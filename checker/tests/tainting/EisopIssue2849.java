// The type arguments of the written enclosing types of a type are checked against the bounds of
// their type parameters, also if the simple name of the type or of an enclosing type is annotated,
// in the component type of an array, and in the bound of a wildcard.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

public class EisopIssue2849 {
    static class Outer<X extends @Untainted Object> {
        class Mid<B extends @Untainted Object> {
            class Inner {}
        }

        class NonGen {
            class Inner {}
        }
    }

    // :: error: (type.argument.type.incompatible)
    Outer<@Tainted String>.@Untainted Mid<@Untainted String>.Inner f1;

    // :: error: (type.argument.type.incompatible)
    Outer<@Tainted String>.@Untainted Mid<@Untainted String> f2;

    // :: error: (type.argument.type.incompatible)
    Outer<@Untainted String>.@Untainted Mid<@Tainted String>.@Untainted Inner f3;

    // :: error: (type.argument.type.incompatible)
    Outer<@Tainted String>.@Untainted Mid<@Untainted String>.Inner[] f4;

    // :: error: (type.argument.type.incompatible)
    List<? extends Outer<@Tainted String>.@Untainted Mid<@Untainted String>.Inner> f5;

    // :: error: (type.argument.type.incompatible)
    Outer<@Tainted String>.@Untainted NonGen.Inner f6;

    Outer<@Untainted String>.@Untainted Mid<@Untainted String>.@Untainted Inner ok1;

    List<? super Outer<@Untainted String>.@Tainted Mid<@Untainted String>.Inner[]> ok2;

    // An annotated simple name in the bound of a wildcard; the written @Untainted type argument of
    // the enclosing type is kept.
    void wildcardAnnotatedNames(
            // :: error: (type.argument.type.incompatible)
            List<? extends Outer<@Tainted String>.@Tainted Mid<@Untainted String>> w1,
            // :: error: (type.argument.type.incompatible)
            List<? super Outer<@Tainted String>.@Tainted Mid<@Untainted String>> w2,
            List<? extends Outer<@Untainted String>.@Tainted Mid<@Untainted String>> ok1,
            List<? super Outer<@Untainted String>.@Tainted Mid<@Untainted String>> ok2) {}

    @SuppressWarnings("unchecked")
    void casts(Object o) {
        // :: error: (type.argument.type.incompatible)
        Object c1 = (List<? extends Outer<@Tainted String>.@Tainted Mid<@Untainted String>>) o;
        Object ok = (List<? extends Outer<@Untainted String>.@Tainted Mid<@Untainted String>>) o;
    }

    void locals() {
        // :: error: (type.argument.type.incompatible)
        Outer<@Tainted String>.@Untainted Mid<@Untainted String>.Inner l1;
        // :: error: (type.argument.type.incompatible)
        Outer<@Tainted String>.@Untainted Mid<@Untainted String> l2;
        // :: error: (type.argument.type.incompatible)
        Outer<@Untainted String>.@Untainted Mid<@Tainted String>.@Untainted Inner l3;
        // :: error: (type.argument.type.incompatible)
        Outer<@Tainted String>.@Untainted Mid<@Untainted String>.Inner[] l4;
        // :: error: (type.argument.type.incompatible)
        Outer<@Tainted String>.@Untainted NonGen.Inner l5;
        Outer<@Untainted String>.@Tainted Mid<@Untainted String>.Inner ok;
    }
}
