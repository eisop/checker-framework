/*
 * @test
 * @summary The enclosing type of an inner superclass is the one that is written in the extends
 *          clause, also if the class that extends it has no tree or an erased one.
 * @compile/fail/ref=WrittenEnclosing.out -implicit:none -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker WrittenEnclosing.java
 * @compile/fail/ref=WrittenEnclosing.out -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker WrittenEnclosing.java WrittenEnclosingOwner.java WrittenEnclosingOuter.java
 * @compile WrittenEnclosingOwner.java WrittenEnclosingOuter.java
 * @compile/fail/ref=WrittenEnclosing.out -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker WrittenEnclosing.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

abstract class ExplicitSub<E> extends WrittenEnclosingOwner.Explicit<E> {
    ExplicitSub(WrittenEnclosingOwner owner, WrittenEnclosingOuter<@Nullable String> outer) {
        owner.super(outer);
    }
}

abstract class InheritedSub<E> extends WrittenEnclosingOwner.NullableOuter.Inherited<E> {
    InheritedSub(WrittenEnclosingOwner.NullableOuter outer) {
        outer.super();
    }
}

class WrittenEnclosing {
    int explicitLength(ExplicitSub<Integer> sub) {
        // This is an error.
        return sub.get().length();
    }

    WrittenEnclosingOuter<@Nullable String>.Inner<Integer> explicit(ExplicitSub<Integer> sub) {
        return sub;
    }

    int implicitLength(WrittenEnclosingOwner.Implicit sub) {
        return sub.get().length();
    }

    int inheritedLength(InheritedSub<Integer> sub) {
        // This is an error.
        return sub.get().length();
    }

    WrittenEnclosingOuter<@Nullable String>.Inner<Integer> inherited(InheritedSub<Integer> sub) {
        return sub;
    }

    int deepOuter(WrittenEnclosingOwner.NullableDeepOwner.MidOwner.DeepSub sub) {
        // This is an error.
        return sub.outer().length();
    }

    int deepMid(WrittenEnclosingOwner.NullableDeepOwner.MidOwner.DeepSub sub) {
        // This is an error.
        return sub.mid().intValue();
    }
}
