/*
 * @test
 * @summary Test that a qualified use of a type variable prints with its qualifier, as in
 * "@Nullable T", and that an error between two uses of the same type variable explains the
 * qualifier, unless the target is a qualified use, too. Also test the note for null, a cast
 * between uses of a type variable, and that -Adetailedmsgtext prints each type on one line.
 *
 * @compile/fail/ref=TypeVariableUseMessage.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Alint=cast:unsafe TypeVariableUseMessage.java
 * @compile/fail/ref=TypeVariableUseMessageDetailed.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Alint=cast:unsafe -Adetailedmsgtext TypeVariableUseMessage.java
 */

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Map;

public class TypeVariableUseMessage {
    Map<String, @Nullable Object> map;

    TypeVariableUseMessage(Map<String, @Nullable Object> map) {
        this.map = map;
    }

    @SuppressWarnings("unchecked")
    <T extends @Nullable Object> T get(String key) {
        return (T) map.get(key);
    }

    <T extends @Nullable Object> void store(T[] array, @Nullable T value) {
        array[0] = value;
    }

    <T extends @Nullable Object> @NonNull T qualifiedTarget(@Nullable T value) {
        return value;
    }

    <T extends @Nullable Object> T returnNull() {
        return null;
    }

    <T extends @Nullable Object> @NonNull T castToNonNull(T value) {
        return (@NonNull T) value;
    }
}
