// An unbound method reference to a member of an inner class of a generic class, written with the
// raw name Outer.Inner, gets the type arguments of the enclosing type from the receiver.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

@SuppressWarnings("rawtypes")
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
        }
    }

    static <A, R> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    void nonNull(Outer<String>.Inner<String> inner, Outer<String>.Plain plain) {
        app(inner, Outer.Inner::t).length();
        app(plain, Outer.Plain::t).length();
        Function<Outer<String>.Inner<String>, String> f = Outer.Inner::t;
    }

    void nullable(
            Outer<@Nullable String>.Inner<String> inner, Outer<@Nullable String>.Plain plain) {
        // :: error: (dereference.of.nullable)
        app(inner, Outer.Inner::t).length();
        // :: error: (dereference.of.nullable)
        app(plain, Outer.Plain::t).length();
    }
}
