/*
 * @test
 * @summary Test that a qualified use of a type variable prints with its qualifier, as in
 * "@Nullable T", and that an error between two uses of the same type variable explains the
 * qualifier, unless the target is a qualified use, too, or the value is a use of another type
 * variable. Also test the note for null and for an argument, a cast between uses of a type
 * variable, that -Aonelinemsg puts the note on the same line, and that -AprintVerboseGenerics
 * prints the qualifier before the bounds.
 *
 * @compile/fail/ref=TypeVariableUseMessage.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Alint=cast:unsafe TypeVariableUseMessage.java
 * @compile/fail/ref=TypeVariableUseMessageOneLine.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Alint=cast:unsafe -Aonelinemsg TypeVariableUseMessage.java
 * @compile/fail/ref=TypeVariableUseMessageVerbose.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Alint=cast:unsafe -AprintVerboseGenerics TypeVariableUseMessage.java
 */

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.Map;

public class TypeVariableUseMessage {
    Map<String, @Nullable Object> map;

    TypeVariableUseMessage(Map<String, @Nullable Object> map) {
        this.map = map;
    }

    @SuppressWarnings({"unchecked", "keyfor:cast.unsafe"})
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

    <T extends @Nullable Object> void argument(List<T> list, @Nullable T value) {
        list.add(value);
    }

    // No note: the value is a use of another type variable.
    <T extends @Nullable Object, S extends T> T otherTypeVariable(@Nullable S value) {
        return value;
    }

    // No error and no note: null is a @Nullable T.
    <T extends @Nullable Object> @Nullable T nullableNull() {
        return null;
    }
}
