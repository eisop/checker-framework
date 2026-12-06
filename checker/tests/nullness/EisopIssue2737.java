// An unbound method reference to a member of an inner class of a generic class, written with the
// raw name Outer.Inner, gets the type arguments of the enclosing type from the receiver.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.BiFunction;
import java.util.function.Function;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2737 {
    class Outer<T extends @Nullable Object> {
        class Inner<V extends CharSequence> {
            T t() {
                throw new Error();
            }
        }

        class Plain {
            T t() {
                throw new Error();
            }

            T id(T x) {
                return x;
            }
        }

        class Mid<U extends @Nullable Object> {
            class Deep {
                T t() {
                    throw new Error();
                }

                U u() {
                    throw new Error();
                }
            }
        }
    }

    static <A, R> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    static <A, B, R> R app2(A a, B b, BiFunction<A, B, R> f) {
        throw new Error();
    }

    void nonNull(Outer<String>.Inner<String> inner, Outer<String>.Plain plain) {
        app(inner, Outer.Inner::t).length();
        app(plain, Outer.Plain::t).length();
        Function<Outer<String>.Inner<String>, String> f = Outer.Inner::t;
        Function<Outer<String>.Plain, String> g = Outer.Plain::t;
        app2(plain, "", Outer.Plain::id).length();
    }

    void wildcards(Outer<? extends String>.Plain plain, Outer<?>.Inner<?> inner) {
        app(plain, Outer.Plain::t).length();
        Object o = app(inner, Outer.Inner::t);
        Function<Outer<? extends String>.Plain, String> f = Outer.Plain::t;
    }

    void innerOfInner(
            Outer<String>.Mid<Integer>.Deep deep,
            Outer<@Nullable String>.Mid<@Nullable Integer>.Deep nullableDeep) {
        app(deep, Outer.Mid.Deep::t).length();
        app(deep, Outer.Mid.Deep::u).intValue();
        // :: error: (dereference.of.nullable)
        app(nullableDeep, Outer.Mid.Deep::t).length();
        // :: error: (dereference.of.nullable)
        app(nullableDeep, Outer.Mid.Deep::u).intValue();
    }

    // A member of a raw receiver type has its erased type, for an inner class with and without
    // type parameters of its own.
    void rawReceiver(Outer.Plain plain, Outer.Inner inner) {
        // :: error: (dereference.of.nullable)
        app2(plain, "", Outer.Plain::id).toString();
        // :: error: (dereference.of.nullable)
        app(inner, Outer.Inner::t).toString();
    }

    void nullable(
            Outer<@Nullable String>.Inner<String> inner, Outer<@Nullable String>.Plain plain) {
        // :: error: (dereference.of.nullable)
        app(inner, Outer.Inner::t).length();
        // :: error: (dereference.of.nullable)
        app(plain, Outer.Plain::t).length();
    }
}
