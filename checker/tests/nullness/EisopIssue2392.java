// A method reference with a raw type to search has the erased return type of the referenced
// method, and the enclosing invocation is not an unchecked invocation.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2392 {
    interface Arg<T> {
        T get();

        List<T> list();
    }

    interface NumArg<T extends Number> {
        T get();
    }

    void rawTypeVariableReturn(Stream<Arg> args) {
        // The erasure of T is its bound, @Nullable Object.
        Stream<@Nullable Object> s = args.map(Arg::get);
        // :: error: (type.arguments.not.inferred)
        Stream<Object> t = args.map(Arg::get);
        // As for the lambda expression.
        // :: error: (type.arguments.not.inferred)
        Stream<Object> u = args.map(a -> a.get());
        String[] a = args.map(Arg::get).toArray(String[]::new);
    }

    void rawBoundedReturn(Stream<NumArg> args) {
        // The erasure of T is its bound, @NonNull Number.
        Stream<Number> s = args.map(NumArg::get);
    }

    void rawGenericReturn(Stream<Arg> args) {
        Stream<List> s = args.map(Arg::list);
        List[] a = args.map(Arg::list).toArray(List[]::new);
    }

    void parameterized(Stream<Arg<String>> args, Stream<Arg<@Nullable String>> nullables) {
        Stream<String> s = args.map(Arg::get);
        Stream<@Nullable String> n = nullables.map(Arg::get);
        // :: error: (type.arguments.not.inferred)
        Stream<String> t = nullables.map(Arg::get);
    }

    static <R> R apply(Function<Arg, R> f) {
        throw new Error();
    }

    void target() {
        @Nullable Object o = apply(Arg::get);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        @NonNull Object p = apply(Arg::get);
        Function<Arg, @Nullable Object> f = Arg::get;
        // :: error: (methodref.return.invalid)
        Function<Arg, Object> g = Arg::get;
    }

    interface Pick<T> {
        T pick(T a);

        <U> U id(U u);
    }

    static <R> R bi(BiFunction<Pick, String, R> f) {
        throw new Error();
    }

    void otherParameter() {
        // The member of the raw type to search is erased: pick and id return the erasure of their
        // return type, @Nullable Object, whatever the type of the other argument.
        // :: error: (dereference.of.nullable)
        bi(Pick::pick).toString();
        // :: error: (dereference.of.nullable)
        bi(Pick::id).toString();
        // :: error: (dereference.of.nullable)
        bi((p, s) -> p.pick(s)).toString();
    }

    static <T> T first(List<T> l) {
        throw new Error();
    }

    static <T extends CharSequence> T firstCs(List<T> l) {
        throw new Error();
    }

    static <R> R applyToList(Function<List, R> f) {
        throw new Error();
    }

    void genericMethodRawParameter() {
        // The type to search is not raw, but first and firstCs need unchecked conversion: their
        // type
        // arguments are resolved without the target type, to their bounds.
        applyToList(EisopIssue2392::firstCs).length();
        // :: error: (dereference.of.nullable)
        applyToList(EisopIssue2392::first).toString();
    }

    static <R> List<R> lists(Function<Arg, List<R>> f) {
        throw new Error();
    }

    void uncheckedInvocation() {
        // The erased return type of list, List, is compatible with List<R> only by unchecked
        // conversion, so lists(Arg::list) has the erased return type of lists.
        List<String> l = lists(Arg::list);
        // :: error: (dereference.of.nullable)
        lists(Arg::list).get(0).toString();
    }
}
