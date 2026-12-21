/*
 * @test
 * @summary The supertypes of a generic superclass that javac reads from the source path and,
 *   because of -implicit:none, does not generate a class file for, keep the annotations on their
 *   type arguments: SourcePathNullableBase implements SourcePathNullableIterable<@Nullable E>.
 *
 * @compile/fail/ref=SourcePathNullable.out -XDrawDiagnostics -Anomsgtext -implicit:none -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathNullable.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

interface SourcePathNullableIterable<T extends @Nullable Object> {}

interface SourcePathNullableBox {
    int size();
}

// This class has to be declared before SourcePathNullable, so that javac desugars it first.
abstract class SourcePathNullableSub<E> extends SourcePathNullableBase<E> {}

public class SourcePathNullable {
    static <T extends @Nullable Object> T first(SourcePathNullableIterable<T> it) {
        throw new AssertionError();
    }

    static int supertype(SourcePathNullableSub<SourcePathNullableBox> s) {
        return first(s).size();
    }
}
