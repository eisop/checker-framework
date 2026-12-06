/*
 * @test
 * @summary Infer type arguments through a superclass read from the source path with -implicit:none.
 * @compile -implicit:none -processor org.checkerframework.checker.nullness.NullnessChecker SourcepathSupertype.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

interface Box {
    int size();
}

// Keep Sub before the client so javac translates its superclass before checking the call.
abstract class Sub<E> extends Base<E> {}

class SourcepathSupertype {
    static <T> T first(Iterable<T> values) {
        throw new AssertionError();
    }

    int size(Sub<@Nullable Box> values) {
        // Base implements Iterable<@NonNull E>, so first returns a non-null Box.
        return first(values).size();
    }
}
