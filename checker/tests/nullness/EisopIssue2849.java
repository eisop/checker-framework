// The type arguments written in the component type of an array, in the bound of a wildcard, in a
// bound of the intersection type of a cast, and on an enclosing type whose simple name is annotated
// are checked against the bounds of their type parameters.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

public class EisopIssue2849 {
    static class Gen<T extends Object> {}

    static class Outer<X extends Object> {
        class Mid<B extends Object> {
            class Inner {}

            class GenInner<C extends Object> {}
        }

        class NonGen {
            class Inner {}
        }
    }

    // The component type of an array.
    void arrays(
            // :: error: (type.argument.type.incompatible)
            Gen<@Nullable String>[] a1,
            // :: error: (type.argument.type.incompatible)
            Gen<@Nullable String>[][] a2,
            // :: error: (type.argument.type.incompatible)
            Gen<@Nullable String> @Nullable [] a3,
            // :: error: (type.argument.type.incompatible)
            Outer<@Nullable String>.Mid<String>.Inner[] a4,
            // :: error: (type.argument.type.incompatible)
            Outer<String>.Mid<@Nullable String>.Inner[] a5,
            // :: error: (type.argument.type.incompatible)
            Outer<String>.Mid<String>.GenInner<@Nullable String>[] a6,
            // :: error: (type.argument.type.incompatible)
            List<Gen<@Nullable String>[]> a7,
            Gen<String>[] ok1,
            Outer<String>.Mid<String>.Inner[] ok2,
            Outer<String>.Mid<String>.GenInner<String>[][] ok3) {}

    @SuppressWarnings("unchecked")
    // :: error: (type.argument.type.incompatible)
    void varargs(Outer<@Nullable String>.Mid<String>.Inner... a) {}

    @SuppressWarnings("unchecked")
    void varargsOk(Outer<String>.Mid<String>.Inner... a) {}

    abstract static class ArrayReturn {
        // :: error: (type.argument.type.incompatible)
        abstract Gen<@Nullable String>[] m1();

        // :: error: (type.argument.type.incompatible)
        abstract Outer<@Nullable String>.Mid<String>.Inner[] m2();

        abstract Outer<String>.Mid<String>.Inner[] ok();
    }

    // The bound of a wildcard.
    void wildcards(
            // :: error: (type.argument.type.incompatible)
            List<? extends Gen<@Nullable String>> w1,
            // :: error: (type.argument.type.incompatible)
            List<? super Gen<@Nullable String>> w2,
            // :: error: (type.argument.type.incompatible)
            List<? extends Outer<@Nullable String>.Mid<String>.Inner> w3,
            // :: error: (type.argument.type.incompatible)
            List<? super Outer<String>.Mid<@Nullable String>.Inner> w4,
            // :: error: (type.argument.type.incompatible)
            List<? extends Gen<@Nullable String>[]> w5,
            // :: error: (type.argument.type.incompatible)
            Map<String, ? extends List<? extends Gen<@Nullable String>>> w6,
            // :: error: (type.argument.type.incompatible)
            List<@NonNull ? extends Gen<@Nullable String>> w7,
            List<? extends Gen<String>> ok1,
            List<? super Outer<String>.Mid<String>.Inner> ok2,
            List<? extends @Nullable Gen<String>> ok3,
            List<?> ok4) {}

    void locals() {
        // :: error: (type.argument.type.incompatible)
        Gen<@Nullable String>[] l1;
        // :: error: (type.argument.type.incompatible)
        List<? extends Outer<@Nullable String>.Mid<String>.Inner> l2;
        // :: error: (type.argument.type.incompatible)
        Outer<@Nullable String>.Mid<String>.Inner[] l3 = null;
        Outer<String>.Mid<String>.Inner[] ok;
    }

    // An annotation on the simple name of a type that has a written enclosing type.
    void annotatedNames(
            // :: error: (type.argument.type.incompatible)
            Outer<@Nullable String>.@Nullable Mid<String> n1,
            // :: error: (type.argument.type.incompatible)
            Outer<@Nullable String>.Mid<String>.@Nullable Inner n2,
            // :: error: (type.argument.type.incompatible)
            Outer<@Nullable String>.Mid<String>.@Nullable GenInner<String> n3,
            // :: error: (type.argument.type.incompatible)
            Outer<String>.Mid<@Nullable String>.@Nullable GenInner<String> n4,
            // :: error: (type.argument.type.incompatible)
            Outer<@Nullable String>.@Nullable Mid<String>[] n5,
            Outer<String>.@Nullable Mid<String> ok1,
            Outer<String>.Mid<String>.@Nullable GenInner<String> ok2) {
        // :: error: (type.argument.type.incompatible)
        Outer<@Nullable String>.@Nullable Mid<String> l1;
        // :: error: (type.argument.type.incompatible)
        Outer<@Nullable String>.Mid<String>.@Nullable GenInner<String> l2;
        Outer<String>.@Nullable Mid<String> ok;
    }

    // An annotated simple name in the bound of a wildcard.
    void wildcardAnnotatedNames(
            // :: error: (type.argument.type.incompatible)
            List<? extends Outer<@Nullable String>.@Nullable Mid<String>> w1,
            // :: error: (type.argument.type.incompatible)
            List<? super Outer<@Nullable String>.@Nullable Mid<String>> w2,
            List<? extends Outer<String>.@Nullable Mid<String>> ok1,
            List<? super Outer<String>.@Nullable Mid<String>> ok2) {}

    // An annotation on the simple name of an enclosing type is an error for the Nullness Checker;
    // the type arguments of the types that enclose it are checked nevertheless.
    void annotatedEnclosingNames(
            // :: error: (nullness.on.outer) :: error: (type.argument.type.incompatible)
            Outer<@Nullable String>.@NonNull Mid<String>.Inner e1,
            // :: error: (nullness.on.outer) :: error: (type.argument.type.incompatible)
            Outer<@Nullable String>.@NonNull Mid<String>.GenInner<String> e2,
            // :: error: (nullness.on.outer) :: error: (type.argument.type.incompatible)
            Outer<@Nullable String>.@NonNull NonGen.Inner e3) {
        // :: error: (nullness.on.outer) :: error: (type.argument.type.incompatible)
        Outer<@Nullable String>.@NonNull Mid<String>.Inner l1;
        // :: error: (nullness.on.outer) :: error: (type.argument.type.incompatible)
        Outer<@Nullable String>.@NonNull Mid<String>.GenInner<String> l2;
        // :: error: (nullness.on.outer) :: error: (type.argument.type.incompatible)
        Outer<@Nullable String>.@NonNull NonGen.Inner l3;
    }

    @SuppressWarnings("unchecked")
    void casts(Object o) {
        // :: error: (type.argument.type.incompatible)
        Object c1 = (Gen<@Nullable String>[]) o;
        // :: error: (type.argument.type.incompatible)
        Object c2 = (Outer<@Nullable String>.Mid<String>.Inner[]) o;
        // :: error: (type.argument.type.incompatible)
        Object c3 = (Gen<@Nullable String> & Serializable) o;
        // :: error: (type.argument.type.incompatible)
        Object c4 = (Serializable & List<Gen<@Nullable String>>) o;
        // :: error: (type.argument.type.incompatible)
        Object c5 = (List<? extends Gen<@Nullable String>>) o;
        // :: error: (type.argument.type.incompatible)
        Object c6 = (List<? super Outer<@Nullable String>.Mid<String>.Inner>) o;
        // :: error: (type.argument.type.incompatible)
        Object c7 = (Outer<@Nullable String>.@Nullable Mid<String>) o;
        Object ok1 = (Outer<String>.Mid<String>.Inner[]) o;
        Object ok2 = (Gen<String> & Serializable) o;
        Object ok3 = (List<? extends Gen<String>>) o;
        Object ok4 = (List<? super Gen<String>[]>) o;
        // :: error: (type.argument.type.incompatible)
        Object c8 = (List<? extends Outer<@Nullable String>.@Nullable Mid<String>>) o;
        Object ok5 = (List<? extends Outer<String>.@Nullable Mid<String>>) o;
    }
}
