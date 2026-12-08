// A method reference to getClass that is an argument of a generic method, whose parameter type is a
// wildcard-parameterized functional interface.

import java.util.function.Supplier;
import java.util.stream.Stream;

public class EisopIssue2762 {
    interface Arg<T> {}

    static <R> R get(Supplier<? extends R> s) {
        return s.get();
    }

    @SuppressWarnings({
        // The receiver of getClass is @GuardSatisfied, which a method reference cannot satisfy.
        "lock:methodref.receiver.invalid",
        "lock:methodref.receiver.bound.invalid"
    })
    Object stream(Stream<Arg<String>> args, Arg<String> arg) {
        get(arg::getClass);
        return args.map(Arg::getClass);
    }
}
