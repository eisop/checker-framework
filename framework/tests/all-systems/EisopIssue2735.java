// A method reference to getClass whose receiver type is raw.

import java.util.function.Function;
import java.util.function.Supplier;

@SuppressWarnings("rawtypes")
public class EisopIssue2735<Q> {
    interface Arg<T> {}

    class Inner<U> {}

    Function<Arg, Class> rawTarget = Arg::getClass;

    Function<Arg, Class<?>> wildcardTarget = Arg::getClass;

    Function<Arg<String>, Class> parameterized = Arg::getClass;

    Function<EisopIssue2735.Inner, Class<?>> rawInner = EisopIssue2735.Inner::getClass;

    Supplier<Class> bound(Arg raw) {
        return raw::getClass;
    }
}
