// A method reference to getClass whose receiver type is raw has the return type Class<? extends
// Arg>, which is non-null.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

@SuppressWarnings("rawtypes")
public class EisopIssue2735<Q> {
    interface Arg<T> {}

    class Inner<U> {}

    Function<Arg, Class> rawTarget = Arg::getClass;

    Function<Arg<String>, Class> parameterized = Arg::getClass;

    Function<Arg, Class<? extends Arg>> extendsTarget = Arg::getClass;

    Function<EisopIssue2735.Inner, Class<?>> rawInner = EisopIssue2735.Inner::getClass;

    String name(Arg a) {
        Function<Arg, Class<?>> f = Arg::getClass;
        return f.apply(a).getName();
    }

    Object stream(Stream<Arg> args) {
        return args.map(Arg::getClass).map(c -> c.getName());
    }

    Supplier<Class> bound(Arg raw) {
        return raw::getClass;
    }

    void nullableArgument() {
        // :: error: (methodref.receiver.invalid)
        Function<@Nullable Arg, Class<?>> f = Arg::getClass;
    }
}
