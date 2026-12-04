/*
 * @test
 * @summary Test that an error for a captured wildcard as the required type gets no note about type
 * variable uses. This test compiles once, because the ids of captured type variables in the
 * messages count up from one compilation to the next in the same JVM.
 *
 * @compile/fail/ref=TypeVariableUseCapture.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker TypeVariableUseCapture.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class TypeVariableUseCapture {
    void capture(List<? extends @Nullable Object> list) {
        list.add(null);
    }
}
