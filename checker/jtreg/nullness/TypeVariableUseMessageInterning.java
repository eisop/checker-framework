/*
 * @test
 * @summary Test that the note for an error between two uses of the same type variable prints an
 * invisible qualifier of the Interning Checker.
 *
 * @compile/fail/ref=TypeVariableUseMessageInterning.out -XDrawDiagnostics -processor org.checkerframework.checker.interning.InterningChecker TypeVariableUseMessageInterning.java
 */

import org.checkerframework.checker.interning.qual.UnknownInterned;

public class TypeVariableUseMessageInterning {
    <X> X ret(@UnknownInterned X v) {
        return v;
    }
}
