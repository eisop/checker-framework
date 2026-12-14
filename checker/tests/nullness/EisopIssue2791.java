// An unbound method reference whose qualifier is a raw type, or a member type of a raw type, is
// checked against its target type like the parameterized form: the type arguments of the
// qualifier come from the first parameter of the function type (JLS 15.13.1).

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.BiFunction;
import java.util.function.Function;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2791 {
    static class Box<T extends @Nullable Object> {
        T get() {
            throw new Error();
        }

        T id(T x) {
            return x;
        }

        <U extends @Nullable Object> T first(U u) {
            throw new Error();
        }
    }

    static class SubBox extends Box<@Nullable String> {}

    class Outer<T extends @Nullable Object> {
        class Plain {
            T t() {
                throw new Error();
            }
        }

        class Inner<V extends @Nullable Object> {
            T t() {
                throw new Error();
            }

            V v() {
                throw new Error();
            }
        }
    }

    static <A, R> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    // :: error: (methodref.return.invalid)
    Function<Box<@Nullable String>, String> raw = Box::get;
    // :: error: (methodref.return.invalid)
    Function<Box<@Nullable String>, String> par = Box<@Nullable String>::get;
    Function<Box<@Nullable String>, @Nullable String> rawOk = Box::get;
    Function<Box<String>, String> rawNonNull = Box::get;

    // The parameterization of Box is a supertype of the first parameter.
    // :: error: (methodref.return.invalid)
    Function<SubBox, String> sub = Box::get;
    Function<SubBox, @Nullable String> subOk = Box::get;

    // :: error: (methodref.param.invalid)
    BiFunction<Box<String>, @Nullable String, @Nullable String> param = Box::id;
    BiFunction<Box<@Nullable String>, @Nullable String, @Nullable String> paramOk = Box::id;

    // :: error: (methodref.return.invalid)
    Function<Outer<@Nullable String>.Plain, String> member = Outer.Plain::t;
    // :: error: (methodref.return.invalid)
    Function<Outer<@Nullable String>.Plain, String> memberPar = Outer<@Nullable String>.Plain::t;
    Function<Outer<@Nullable String>.Plain, @Nullable String> memberOk = Outer.Plain::t;
    Function<Outer<String>.Plain, String> memberNonNull = Outer.Plain::t;

    // :: error: (methodref.return.invalid)
    Function<Outer<@Nullable String>.Inner<String>, String> inner = Outer.Inner::t;
    Function<Outer<@Nullable String>.Inner<String>, String> innerOk = Outer.Inner::v;
    // :: error: (methodref.return.invalid)
    Function<Outer<String>.Inner<@Nullable String>, String> innerV = Outer.Inner::v;

    Function<Box<? extends String>, String> wildcard = Box::get;
    // :: error: (methodref.return.invalid)
    Function<Box<? extends @Nullable String>, String> wildcardNullable = Box::get;
    Function<Outer<? extends String>.Plain, String> memberWildcard = Outer.Plain::t;

    void genericMethodArgument(Box<String> box, Box<@Nullable String> nullableBox) {
        app(box, Box::get).length();
        // :: error: (dereference.of.nullable)
        app(nullableBox, Box::get).length();
        // :: error: (methodref.return.invalid)
        EisopIssue2791.<Box<@Nullable String>, String>app(nullableBox, Box::get);
    }

    // For a generic method, type argument inference also covers the return type, so an
    // incompatible return type makes inference fail, with a raw or a parameterized qualifier.
    // :: error: (type.arguments.not.inferred)
    BiFunction<Box<@Nullable String>, Integer, String> generic = Box::first;
    // :: error: (type.arguments.not.inferred)
    BiFunction<Box<@Nullable String>, Integer, String> genericPar = Box<@Nullable String>::first;
    BiFunction<Box<@Nullable String>, Integer, @Nullable String> genericOk = Box::first;
    BiFunction<Box<String>, Integer, String> genericNonNull = Box::first;

    // The type to search is the raw type, whose members have their erased types.
    Function<Box, @Nullable Object> rawTarget = Box::get;
}
