// A method reference to getClass whose receiver type is raw.

import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Function;
import java.util.stream.Stream;

@SuppressWarnings("rawtypes")
public class EisopIssue2735 {
    interface Arg<T> {}

    Function<Arg, Class> rawTarget = Arg::getClass;

    Function<Arg, Class<?>> wildcardTarget = Arg::getClass;

    Object stream(Stream<Arg> args) {
        return args.map(Arg::getClass);
    }

    // The bound of the captured type argument is the erased receiver type, which is @Tainted.
    // :: error: (methodref.return.invalid)
    Function<Arg, Class<? extends @Untainted Arg>> untaintedBound = Arg::getClass;
}
