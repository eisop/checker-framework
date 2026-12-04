// The result of a method reference to getClass whose receiver type is raw is non-null.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

@SuppressWarnings("rawtypes")
public class EisopIssue2735 {
    interface Arg<T> {}

    String name(Arg a) {
        Function<Arg, Class<?>> f = Arg::getClass;
        return f.apply(a).getName();
    }

    void nullableArgument() {
        // :: error: (methodref.receiver.invalid)
        Function<@Nullable Arg, Class<?>> f = Arg::getClass;
    }
}
