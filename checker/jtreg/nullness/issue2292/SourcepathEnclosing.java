/*
 * @test
 * @summary Preserve the enclosing type of an inner superclass read from the source path.
 * @compile/fail/ref=SourcepathEnclosing.out -implicit:none -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker SourcepathEnclosing.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

abstract class ExplicitSub<E> extends Owner.Explicit<E> {
    ExplicitSub(Owner owner, Outer<@Nullable String> outer) {
        owner.super(outer);
    }
}

abstract class InheritedSub<E> extends Owner.NullableOuter.Inherited<E> {
    InheritedSub(Owner.NullableOuter outer) {
        outer.super();
    }
}

class SourcepathEnclosing {
    int length(ExplicitSub<Integer> sub) {
        return sub.get().length();
    }

    Outer<@Nullable String>.Inner<Integer> explicit(ExplicitSub<Integer> sub) {
        return sub;
    }

    Outer<@Nullable String>.Inner<Integer> inherited(InheritedSub<Integer> sub) {
        return sub;
    }
}
