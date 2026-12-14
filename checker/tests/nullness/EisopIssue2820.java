// A type that names the member class Inner through a class that inherits it. The type arguments of
// the class that declares Inner are those that the written type passes to it; the written type
// arguments are checked against the bounds of the classes that the type names.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class EisopIssue2820 {
    static class Super<T> {
        class Inner {
            T t;

            Inner(T t) {
                this.t = t;
            }
        }
    }

    static class Outer<X> {
        class Sub<B> extends Super<B> {}
    }

    static class Flat<B> extends Super<B> {}

    interface Getter<T> {
        T get();
    }

    interface Iface<T> {
        class Nested {}
    }

    static class Impl implements Iface<String> {}

    static class Bounded<X extends Object> {
        class Sub<B extends Object> extends Super<B> {}
    }

    static class Top<A> {
        class Base<T> {
            class Inner {
                T t;
                A a;

                Inner(T t, A a) {
                    this.t = t;
                    this.a = a;
                }
            }
        }

        class Sub<B> extends Base<B> {}

        class OtherTop<B> extends Top<B>.Base<A> {
            OtherTop(Top<B> top) {
                top.super();
            }
        }
    }

    void superIsStatic(Super<@Nullable String>.Inner nble, Super<String>.Inner nn) {
        Outer<String>.Sub<@Nullable String>.Inner l1 = nble;
        // :: error: (assignment.type.incompatible)
        Outer<String>.Sub<String>.Inner l2 = nble;
        Outer<String>.Sub<String>.Inner l3 = nn;
        // :: error: (assignment.type.incompatible)
        Outer<String>.Sub<@Nullable String>.Inner l4 = nn;
        // The type argument of Outer is not one of Super.
        Outer<@Nullable String>.Sub<String>.Inner l5 = nn;
        // :: error: (dereference.of.nullable)
        l1.t.toString();
        l3.t.toString();
        l5.t.toString();
        nble = l1;
        // :: error: (assignment.type.incompatible)
        nble = l3;
        nn = l3;
        // :: error: (assignment.type.incompatible)
        nn = l1;
    }

    void subclassIsNotInner(Super<@Nullable String>.Inner nble, Super<String>.Inner nn) {
        Flat<@Nullable String>.Inner l1 = nble;
        // :: error: (assignment.type.incompatible)
        Flat<String>.Inner l2 = nble;
        Flat<String>.Inner l3 = nn;
        // :: error: (assignment.type.incompatible)
        Flat<@Nullable String>.Inner l4 = nn;
    }

    void bounds() {
        // :: error: (type.argument.type.incompatible)
        Bounded<String>.Sub<@Nullable String>.Inner l1;
        // :: error: (type.argument.type.incompatible)
        Bounded<@Nullable String>.Sub<String>.Inner l2;
        Bounded<String>.Sub<String>.Inner l3;
    }

    // :: error: (type.argument.type.incompatible)
    Bounded<@Nullable String>.Sub<String>.Inner returnTypeBounds() {
        throw new Error();
    }

    void superIsInner(Top<String>.Base<@Nullable String>.Inner base) {
        Top<@Nullable String>.Sub<String>.Inner l1 =
                new Top<@Nullable String>().new Sub<String>().new Inner("", null);
        l1.t.toString();
        // :: error: (dereference.of.nullable)
        l1.a.toString();
        Top<String>.Sub<@Nullable String>.Inner l2 = base;
        // :: error: (dereference.of.nullable)
        l2.t.toString();
        l2.a.toString();
        // :: error: (assignment.type.incompatible)
        Top<String>.Sub<String>.Inner l3 = base;
        // :: error: (assignment.type.incompatible)
        Top<@Nullable String>.Sub<@Nullable String>.Inner l4 = base;
        // OtherTop<B> in Top<A> is a Top<B>.Base<A>.
        Top<@Nullable String>.OtherTop<String>.Inner l5 =
                new Top<@Nullable String>().new OtherTop<String>(new Top<String>())
                .new Inner(null, "");
        // :: error: (dereference.of.nullable)
        l5.t.toString();
        l5.a.toString();
    }

    void typeArguments(Top<String>.Base<@Nullable String>.Inner base) {
        List<Top<String>.Sub<@Nullable String>.Inner> l1 = new ArrayList<>();
        // :: error: (dereference.of.nullable)
        l1.get(0).t.toString();
        l1.add(base);
        List<Top<String>.Sub<String>.Inner> l2 = new ArrayList<>();
        // :: error: (argument.type.incompatible)
        l2.add(base);
    }

    // The types of fields, parameters, and return types are those of their trees: javac writes the
    // positions of their type annotations within the written type, not within Super<...>.Inner.

    Outer<@Nullable String>.Sub<String>.Inner outerField =
            new Outer<@Nullable String>().new Sub<String>().new Inner("");
    Outer<String>.Sub<@Nullable String>.Inner subField =
            new Outer<String>().new Sub<@Nullable String>().new Inner(null);
    Top<String>.Sub<@Nullable String>.Inner topField =
            new Top<String>().new Sub<@Nullable String>().new Inner(null, "");

    void fields(Super<String>.Inner nn, Super<@Nullable String>.Inner nble) {
        outerField = nn;
        // :: error: (assignment.type.incompatible)
        outerField = nble;
        outerField.t.toString();
        subField = nble;
        // :: error: (assignment.type.incompatible)
        subField = nn;
        // :: error: (dereference.of.nullable)
        subField.t.toString();
        // :: error: (dereference.of.nullable)
        topField.t.toString();
    }

    void outerParam(Outer<@Nullable String>.Sub<String>.Inner p) {
        p.t.toString();
    }

    void subParam(Outer<String>.Sub<@Nullable String>.Inner p) {
        // :: error: (dereference.of.nullable)
        p.t.toString();
    }

    void listParam(List<Outer<@Nullable String>.Sub<String>.Inner> l) {
        l.get(0).t.toString();
    }

    @SafeVarargs
    private final void varargsParam(Outer<String>.Sub<@Nullable String>.Inner... a) {
        // :: error: (dereference.of.nullable)
        a[0].t.toString();
    }

    void params(Super<String>.Inner nn, Super<@Nullable String>.Inner nble) {
        outerParam(nn);
        // :: error: (argument.type.incompatible)
        outerParam(nble);
        subParam(nble);
        // :: error: (argument.type.incompatible)
        subParam(nn);
        varargsParam(nble, nble);
        // :: error: (argument.type.incompatible)
        varargsParam(nn);
    }

    Outer<@Nullable String>.Sub<String>.Inner outerReturn() {
        throw new Error();
    }

    Outer<String>.Sub<@Nullable String>.Inner subReturn() {
        throw new Error();
    }

    Outer<String>.Sub<@Nullable String>.Inner subReturnWithParam(@Nullable String s) {
        throw new Error();
    }

    void returns() {
        outerReturn().t.toString();
        // :: error: (dereference.of.nullable)
        subReturn().t.toString();
        // :: error: (dereference.of.nullable)
        subReturnWithParam(null).t.toString();
    }

    <Z extends Outer<@Nullable String>.Sub<String>.Inner> void outerBound(Z z) {
        z.t.toString();
    }

    <Z extends Outer<String>.Sub<@Nullable String>.Inner> void subBound(Z z) {
        // :: error: (dereference.of.nullable)
        z.t.toString();
    }

    static class OuterBound<Z extends Outer<@Nullable String>.Sub<String>.Inner> {
        void m(Z z) {
            z.t.toString();
        }
    }

    static class SubBound<Z extends Outer<String>.Sub<@Nullable String>.Inner> {
        void m(Z z) {
            // :: error: (dereference.of.nullable)
            z.t.toString();
        }
    }

    class OuterExtends extends Outer<@Nullable String>.Sub<String>.Inner {
        OuterExtends(Outer<@Nullable String>.Sub<String> s) {
            s.super("");
        }

        void m() {
            t.toString();
        }
    }

    class SubExtends extends Outer<String>.Sub<@Nullable String>.Inner {
        SubExtends(Outer<String>.Sub<@Nullable String> s) {
            s.super(null);
        }

        void m() {
            // :: error: (dereference.of.nullable)
            t.toString();
        }
    }

    <Z extends Outer<String>.Sub<String>.Inner & Getter<@Nullable String>> void intersection1(Z z) {
        z.t.toString();
        // :: error: (dereference.of.nullable)
        z.get().toString();
    }

    <Z extends Outer<String>.Sub<@Nullable String>.Inner & Getter<String>> void intersection2(Z z) {
        // :: error: (dereference.of.nullable)
        z.t.toString();
        z.get().toString();
    }

    static class Ctor {
        Ctor(Outer<@Nullable String>.Sub<String>.Inner p) {
            p.t.toString();
        }
    }

    void constructor(Super<String>.Inner nn, Super<@Nullable String>.Inner nble) {
        new Ctor(nn);
        // :: error: (argument.type.incompatible)
        new Ctor(nble);
    }

    void lambda() {
        Consumer<Outer<String>.Sub<@Nullable String>.Inner> c =
                // :: error: (dereference.of.nullable)
                (Outer<String>.Sub<@Nullable String>.Inner x) -> x.t.toString();
        Consumer<Outer<@Nullable String>.Sub<String>.Inner> d =
                (Outer<@Nullable String>.Sub<String>.Inner x) -> x.t.toString();
    }

    void forEach(
            List<Outer<String>.Sub<@Nullable String>.Inner> l,
            List<Outer<@Nullable String>.Sub<String>.Inner> m) {
        for (Outer<String>.Sub<@Nullable String>.Inner x : l) {
            // :: error: (dereference.of.nullable)
            x.t.toString();
        }
        for (Outer<@Nullable String>.Sub<String>.Inner x : m) {
            x.t.toString();
        }
    }

    void wildcards(
            List<? extends Outer<String>.Sub<@Nullable String>.Inner> l,
            List<? extends Outer<@Nullable String>.Sub<String>.Inner> m) {
        // :: error: (dereference.of.nullable)
        l.get(0).t.toString();
        m.get(0).t.toString();
    }

    void arrays(
            Outer<@Nullable String>.Sub<String>.Inner[] a,
            Outer<String>.Sub<@Nullable String>.Inner[] b) {
        a[0].t.toString();
        // :: error: (dereference.of.nullable)
        b[0].t.toString();
    }

    void otherObject(EisopIssue2820 o) {
        o.outerField.t.toString();
        // :: error: (dereference.of.nullable)
        o.subField.t.toString();
    }

    void staticNested(Impl.@Nullable Nested n, Impl.Nested m) {
        // :: error: (dereference.of.nullable)
        n.toString();
        m.toString();
    }

    <Z extends Outer<@Nullable String>.Sub<String>.Inner> Z outerBoundReturn() {
        throw new Error();
    }

    <Z extends Outer<String>.Sub<@Nullable String>.Inner> Z subBoundReturn() {
        throw new Error();
    }

    <Z extends Outer<@Nullable String>.Sub<String>.Inner> void outerBoundParam(Z z) {}

    <Z extends Outer<String>.Sub<@Nullable String>.Inner> void subBoundParam(Z z) {}

    void boundsAtCallSites(Super<String>.Inner nn, Super<@Nullable String>.Inner nble) {
        outerBoundReturn().t.toString();
        // :: error: (dereference.of.nullable)
        subBoundReturn().t.toString();
        this.<Super<String>.Inner>outerBoundReturn();
        // :: error: (type.argument.type.incompatible)
        this.<Super<@Nullable String>.Inner>outerBoundReturn();
        // :: error: (type.argument.type.incompatible)
        this.<Super<String>.Inner>subBoundReturn();
        this.<Super<@Nullable String>.Inner>subBoundReturn();
        outerBoundParam(nn);
        // :: error: (type.arguments.not.inferred)
        outerBoundParam(nble);
        // :: error: (type.arguments.not.inferred)
        subBoundParam(nn);
        subBoundParam(nble);
    }

    void classBoundsAtUses(
            OuterBound<Super<String>.Inner> o1,
            // :: error: (type.argument.type.incompatible)
            OuterBound<Super<@Nullable String>.Inner> o2,
            // :: error: (type.argument.type.incompatible)
            SubBound<Super<String>.Inner> s1,
            SubBound<Super<@Nullable String>.Inner> s2) {}

    <Z extends Outer<String>.Sub<@Nullable String>.Inner & Getter<Z>> void fBounded1(Z z) {
        // :: error: (dereference.of.nullable)
        z.t.toString();
        // :: error: (dereference.of.nullable)
        z.get().t.toString();
    }

    <Z extends Outer<@Nullable String>.Sub<String>.Inner & Getter<Z>> void fBounded2(Z z) {
        z.t.toString();
        z.get().t.toString();
    }

    static class FBounded<Z extends Outer<String>.Sub<@Nullable String>.Inner & Getter<Z>> {
        void m(Z z) {
            // :: error: (dereference.of.nullable)
            z.t.toString();
            // :: error: (dereference.of.nullable)
            z.get().t.toString();
        }
    }

    static class Overridden {
        void m(Outer<@Nullable String>.Sub<String>.Inner p) {}

        Outer<String>.Sub<@Nullable String>.Inner r() {
            throw new Error();
        }
    }

    static class SameOverride extends Overridden {
        @Override
        void m(Super<String>.Inner p) {}

        @Override
        Super<@Nullable String>.Inner r() {
            throw new Error();
        }
    }

    static class WrongOverride extends Overridden {
        @Override
        // :: error: (override.param.invalid)
        void m(Super<@Nullable String>.Inner p) {}

        @Override
        // :: error: (override.return.invalid)
        Super<String>.Inner r() {
            throw new Error();
        }
    }

    static class SubBoundField<Z extends Outer<String>.Sub<@Nullable String>.Inner> {
        Z z;

        SubBoundField(Z z) {
            this.z = z;
        }
    }

    static class OuterBoundField<Z extends Outer<@Nullable String>.Sub<String>.Inner> {
        Z z;

        OuterBoundField(Z z) {
            this.z = z;
        }
    }

    void classBoundsWildcards(SubBoundField<?> s, OuterBoundField<?> o) {
        // :: error: (dereference.of.nullable)
        s.z.t.toString();
        o.z.t.toString();
    }

    void classBoundsDiamond(Super<String>.Inner nn, Super<@Nullable String>.Inner nble) {
        // :: error: (dereference.of.nullable)
        new SubBoundField<>(nble).z.t.toString();
        new OuterBoundField<>(nn).z.t.toString();
        // :: error: (type.arguments.not.inferred)
        new OuterBoundField<>(nble);
        // :: error: (type.arguments.not.inferred)
        new SubBoundField<>(nn);
    }

    // An annotation before the type of a declaration is in its modifiers, not in its type tree.

    @Nullable List<Flat<String>.Inner> nullableListField = null;

    @Nullable List<Flat<String>.Inner> nullableListReturn() {
        return null;
    }

    void nullableListParam(@Nullable List<Flat<String>.Inner> l) {
        // :: error: (dereference.of.nullable)
        l.size();
    }

    void modifierAnnotations(
            List<Flat<String>.Inner> nn, @Nullable List<Flat<String>.Inner> @Nullable [] a) {
        nullableListParam(null);
        nullableListParam(nn);
        // :: error: (dereference.of.nullable)
        nullableListField.size();
        // :: error: (dereference.of.nullable)
        nullableListReturn().size();
        // :: error: (accessing.nullable) :: error: (dereference.of.nullable)
        a[0].size();
    }

    // A qualifier on a type variable that is a type argument of an enclosing type.
    static class TypeVariables<T extends Object, N extends @Nullable Object> {
        Flat<@Nullable T>.Inner nullableT;
        Flat<@NonNull N>.Inner nonNullN;

        TypeVariables(Flat<@Nullable T>.Inner a, Flat<@NonNull N>.Inner b) {
            nullableT = a;
            nonNullN = b;
        }

        void params(Flat<@Nullable T>.Inner a, Flat<@NonNull N>.Inner b, Flat<N>.Inner c) {
            // :: error: (dereference.of.nullable)
            a.t.toString();
            b.t.toString();
            // :: error: (dereference.of.nullable)
            c.t.toString();
        }

        Flat<@Nullable T>.Inner nullableTReturn() {
            throw new Error();
        }

        Flat<@NonNull N>.Inner nonNullNReturn() {
            throw new Error();
        }

        void locals(Super<@Nullable T>.Inner pa, Super<@NonNull N>.Inner pb) {
            Super<@Nullable T>.Inner la = pa;
            Super<@NonNull N>.Inner lb = pb;
            // :: error: (dereference.of.nullable)
            la.t.toString();
            lb.t.toString();
        }

        void fieldsAndReturns() {
            // :: error: (dereference.of.nullable)
            nullableT.t.toString();
            nonNullN.t.toString();
            // :: error: (dereference.of.nullable)
            nullableTReturn().t.toString();
            nonNullNReturn().t.toString();
        }
    }

    // An annotation that is both a type annotation and a declaration annotation applies in both
    // ways: the declaration annotation to the array, the variable, or the return type, and the
    // type annotation to the leftmost type of the written name, which for Flat<String>.Inner is
    // the outer type Flat, as for Super<String>.Inner.

    @org.jetbrains.annotations.Nullable List<Flat<String>.Inner>[] mixedArrayField;

    // :: error: (nullness.on.outer)
    @org.jetbrains.annotations.Nullable Flat<String>.Inner mixedField;

    // :: error: (nullness.on.outer)
    @org.jetbrains.annotations.Nullable Flat<String>.Inner mixedReturn() {
        return null;
    }

    // :: error: (nullness.on.outer)
    void mixed(@org.jetbrains.annotations.Nullable Flat<String>.Inner p) {
        // :: error: (dereference.of.nullable)
        p.toString();
        // :: error: (dereference.of.nullable)
        mixedField.toString();
        // :: error: (dereference.of.nullable)
        mixedReturn().toString();
        // :: error: (dereference.of.nullable)
        mixedArrayField.toString();
        // :: error: (nullness.on.outer)
        @org.jetbrains.annotations.Nullable Flat<String>.Inner l = null;
    }
}
