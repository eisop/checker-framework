/*
 * @test
 * @summary Test that -Adetailedmsgtext prints only the types as the arguments of an error that has
 * a note, and the note as part of the human-readable message.
 *
 * @compile/fail/ref=TypeVariableUseNote.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Adetailedmsgtext TypeVariableUseNote.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

public class TypeVariableUseNote {
    <T extends @Nullable Object> T ret(@Nullable T value) {
        return value;
    }
}
