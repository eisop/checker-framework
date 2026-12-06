// A method reference to getClass whose receiver type is raw.

import java.util.function.Function;
import java.util.function.Supplier;

// The Lock Checker rejects method references to methods with a @GuardSatisfied receiver, such as
// getClass: https://github.com/eisop/checker-framework/issues/2789
@SuppressWarnings({
    "rawtypes",
    "lock:methodref.receiver.invalid",
    "lock:methodref.receiver.bound.invalid"
})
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
