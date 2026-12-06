// A method reference to getClass whose receiver type is raw.

import java.util.function.Function;
import java.util.function.Supplier;

@SuppressWarnings("rawtypes")
public class EisopIssue2735 {
    interface Arg<T> {}

    Function<Arg, Class> rawTarget = Arg::getClass;

    Function<Arg, Class<?>> wildcardTarget = Arg::getClass;

    Function<Arg<String>, Class> parameterized = Arg::getClass;

    Supplier<Class> bound(Arg raw) {
        return raw::getClass;
    }
}
