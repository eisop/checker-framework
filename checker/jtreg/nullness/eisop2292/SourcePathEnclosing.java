/*
 * @test
 * @summary The enclosing type of an inner superclass is the one that is written in the extends
 *          clause, also if the class that extends it has no tree or an erased one.
 * @compile/fail/ref=SourcePathEnclosing.out -implicit:none -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathEnclosing.java
 * @compile/fail/ref=SourcePathEnclosing.out -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathEnclosing.java SourcePathEnclosingOwner.java SourcePathEnclosingOuter.java
 * @compile SourcePathEnclosingOwner.java SourcePathEnclosingOuter.java
 * @compile/fail/ref=SourcePathEnclosing.out -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathEnclosing.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

abstract class ExplicitSub<E> extends SourcePathEnclosingOwner.Explicit<E> {
    ExplicitSub(SourcePathEnclosingOwner owner, SourcePathEnclosingOuter<@Nullable String> outer) {
        owner.super(outer);
    }
}

abstract class InheritedSub<E> extends SourcePathEnclosingOwner.NullableOuter.Inherited<E> {
    InheritedSub(SourcePathEnclosingOwner.NullableOuter outer) {
        outer.super();
    }
}

class SourcePathEnclosing {
    int explicitLength(ExplicitSub<Integer> sub) {
        // This is an error.
        return sub.get().length();
    }

    SourcePathEnclosingOuter<@Nullable String>.Inner<Integer> explicit(ExplicitSub<Integer> sub) {
        return sub;
    }

    int implicitLength(SourcePathEnclosingOwner.Implicit sub) {
        return sub.get().length();
    }

    int inheritedLength(InheritedSub<Integer> sub) {
        // This is an error.
        return sub.get().length();
    }

    SourcePathEnclosingOuter<@Nullable String>.Inner<Integer> inherited(InheritedSub<Integer> sub) {
        return sub;
    }

    int deepOuter(SourcePathEnclosingOwner.NullableDeepOwner.MidOwner.DeepSub sub) {
        // This is an error.
        return sub.outer().length();
    }

    int deepMid(SourcePathEnclosingOwner.NullableDeepOwner.MidOwner.DeepSub sub) {
        // This is an error.
        return sub.mid().intValue();
    }
}
