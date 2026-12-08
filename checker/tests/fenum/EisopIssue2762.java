// A method reference to getClass returns Class<? extends @FenumTop Arg>.  The function type of a
// method reference whose target type is a wildcard-parameterized functional interface keeps the
// qualifiers of the wildcards in the inferred type argument.  The lambdas are for comparison.

import org.checkerframework.checker.fenum.qual.FenumTop;

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

public class EisopIssue2762 {
    interface Arg<T> {}

    static class NonGeneric {}

    static List<? extends @FenumTop NonGeneric> tops(NonGeneric n) {
        throw new Error();
    }

    static <R> R get(Supplier<? extends R> s) {
        return s.get();
    }

    Object unbound(Stream<Arg<String>> args) {
        return args.map(Arg::getClass);
    }

    Object unboundNonGeneric(Stream<NonGeneric> args) {
        return args.map(NonGeneric::getClass);
    }

    Object bound(Arg<String> arg) {
        return get(arg::getClass);
    }

    Object lambda(Stream<Arg<String>> args) {
        return args.map(x -> x.getClass());
    }

    void declaredWildcard(Stream<NonGeneric> args) {
        args.map(EisopIssue2762::tops);
        args.map(x -> tops(x));
        Stream<? extends List<? extends @FenumTop NonGeneric>> s = args.map(EisopIssue2762::tops);
    }

    void topIsKept(Stream<NonGeneric> args) {
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        Stream<? extends List<? extends NonGeneric>> s = args.map(EisopIssue2762::tops);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        Stream<? extends Class<? extends NonGeneric>> c = args.map(NonGeneric::getClass);
    }
}
