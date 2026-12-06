/*
 * @test
 * @summary Use the declaring class's defaults for supertypes read from the source path.
 * @compile/fail/ref=SourcepathDefaults.out -implicit:none -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker SourcepathDefaults.java
 */

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;
import org.checkerframework.framework.qual.TypeUseLocation;

interface ValueSource<T> {
    T get();
}

@DefaultQualifier(value = NonNull.class, locations = TypeUseLocation.TYPE_VARIABLE_USE)
class DefaultParent<T> {}

class DefaultedSub<T> extends DefaultedBase<@NonNull T> {}

class SourcepathDefaults {
    static <T> T first(ValueSource<T> source) {
        return source.get();
    }

    int length(DefaultedSub<String> sub) {
        return first(sub).length();
    }

    DefaultParent<@Nullable String> parent(DefaultedSub<String> sub) {
        return sub;
    }
}
