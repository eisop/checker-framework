// Test case for EISOP issue 2392:
// https://github.com/eisop/checker-framework/issues/2392

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

@SuppressWarnings({"rawtypes", "unchecked"})
class EisopIssue2392 {
    interface Arg<T> {
        T get();

        String name();

        List<T> list();
    }

    interface NumArg<T extends Number> {
        T get();
    }

    // The type before :: and the parameter type of the function type are both raw: javac searches
    // the raw type, so the return type of get is Object and map is not an unchecked invocation.
    String[] rawTypeVariableReturn(Stream<Arg> args) {
        return args.map(Arg::get).toArray(String[]::new);
    }

    String[] rawProperReturn(Stream<Arg> args) {
        return args.map(Arg::name).toArray(String[]::new);
    }

    List[] rawGenericReturn(Stream<Arg> args) {
        return args.map(Arg::list).toArray(List[]::new);
    }

    Integer[] rawBoundedReturn(Stream<NumArg> args) {
        Stream<Number> numbers = args.map(NumArg::get);
        return args.map(NumArg::get).toArray(Integer[]::new);
    }

    static <R> List<R> lists(Function<Arg, List<R>> f) {
        throw new Error();
    }

    // The erased return type of list, List, is compatible with List<R> only by unchecked
    // conversion, so this is an unchecked invocation of lists.
    List<String> uncheckedReturn() {
        return lists(Arg::list);
    }

    // The parameter type of the function type is parameterized, so javac searches Arg<String>.
    String[] parameterized(Stream<Arg<String>> args) {
        return args.map(Arg::get).toArray(String[]::new);
    }

    interface Two<A, B extends Number> {
        Map<A, B> map();
    }

    static Set keys(Map m) {
        throw new Error();
    }

    Set[] chain(Stream<Two> twos) {
        return twos.map(Two::map).map(EisopIssue2392::keys).toArray(Set[]::new);
    }

    ArrayList[] constructorReference(Stream<Collection> colls) {
        return colls.map(ArrayList::new).toArray(ArrayList[]::new);
    }
}
