/*
 * @test
 * @summary The superclass of a generic superclass that javac reads from the source path and,
 *   because of -implicit:none, does not generate a class file for, keeps its type argument:
 *   SourcePathGenericBase<E> extends SourcePathParent<@Nullable E>.  With the erased tree, the
 *   superclass was the raw SourcePathParent, and the errors below were missed.
 *
 * @compile/fail/ref=SourcePathExtends.out -XDrawDiagnostics -Anomsgtext -implicit:none -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathExtends.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

// This class has to be declared before SourcePathExtends, so that javac desugars it first.
abstract class SourcePathTrigger<E> extends SourcePathGenericBase<E> {}

public class SourcePathExtends {
    SourcePathParent<@Nullable String> nullableArgument(SourcePathTrigger<String> a) {
        return a;
    }

    SourcePathParent<String> nonNullArgument(SourcePathTrigger<String> a) {
        return a;
    }

    int dereference(SourcePathTrigger<String> a) {
        return a.get().length();
    }
}
