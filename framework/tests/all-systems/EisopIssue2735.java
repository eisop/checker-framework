// A method reference to getClass whose receiver type is raw.

import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

@SuppressWarnings("rawtypes")
public class EisopIssue2735 {
    interface Arg<T> {}

    Function<Arg, Class> rawTarget = Arg::getClass;

    Function<Arg, Class<?>> wildcardTarget = Arg::getClass;

    Function<Arg<String>, Class> parameterized = Arg::getClass;

    Object stream(Stream<Arg> args) {
        return args.map(Arg::getClass);
    }

    Supplier<Class> bound(Arg raw) {
        return raw::getClass;
    }

    Class invocation(Arg raw) {
        return raw.getClass();
    }
}
