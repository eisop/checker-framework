/*
 * @test
 *
 * @summary Test that the value of -AresolveReflection turns the resolution of reflection on or off,
 * which decides whether the MethodVal Checker is a subchecker.
 *
 * @compile/fail/ref=ResolveReflectionValue.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext ResolveReflectionValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AresolveReflection ResolveReflectionValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AresolveReflection=true ResolveReflectionValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AresolveReflection=on ResolveReflectionValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AresolveReflection=debug ResolveReflectionValue.java
 * @compile/fail/ref=ResolveReflectionValue.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AresolveReflection=false ResolveReflectionValue.java
 * @compile/fail/ref=ResolveReflectionValue.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AresolveReflection=off ResolveReflectionValue.java
 */

import org.checkerframework.common.reflection.qual.MethodVal;

import java.lang.reflect.Method;

public class ResolveReflectionValue {
    String name() {
        return "";
    }

    int test(
            @MethodVal(className = "ResolveReflectionValue", methodName = "name", params = 0) Method m)
            throws Exception {
        return m.invoke(this).hashCode();
    }
}
