// A method reference to a member of an inner class whose enclosing type has type arguments: the
// type arguments of the enclosing type are used in the type of the referenced method.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2765 {
    class Outer<T extends @Nullable Object> {
        class Plain {
            T t() {
                throw new Error();
            }

            class Deep {
                T t() {
                    throw new Error();
                }
            }
        }

        class Inner<V> {
            T t() {
                throw new Error();
            }
        }
    }

    // Inherits the member classes of Outer, with other type parameters.
    class Sub<A, B extends @Nullable Object> extends Outer<B> {}

    // The enclosing type of an anonymous class is the type of the outer instance of its
    // superclass, not of the class that lexically encloses it.
    static class Lexical<C extends @Nullable Object> {
        class Plain {}

        void anonymous(Lexical<String> ls, EisopIssue2765.Outer<String> nn) {
            Object lexical =
                    sup(
                            ls.new Plain() {
                                        C lex() {
                                            throw new Error();
                                        }
                                    }
                                    ::lex);
            // :: error: (dereference.of.nullable)
            lexical.toString();
            sup(nn.new Plain() {}::t).toString();
        }
    }

    static <A, R> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    static <R> R sup(Supplier<R> f) {
        throw new Error();
    }

    void unboundNullable(Outer<@Nullable String>.Plain plain) {
        app(plain, Outer<@Nullable String>.Plain::t);
        @Nullable String s = app(plain, Outer<@Nullable String>.Plain::t);
        // :: error: (dereference.of.nullable)
        app(plain, Outer<@Nullable String>.Plain::t).toString();
    }

    void unboundNonNull(Outer<String>.Plain plain) {
        app(plain, Outer<String>.Plain::t).toString();
    }

    void bound(Outer<@Nullable String>.Plain nble, Outer<String>.Plain nn) {
        sup(nble::t);
        // :: error: (dereference.of.nullable)
        sup(nble::t).toString();
        sup(nn::t).toString();
    }

    void deep(Outer<@Nullable String>.Plain.Deep nble, Outer<String>.Plain.Deep nn) {
        // :: error: (dereference.of.nullable)
        app(nble, Outer<@Nullable String>.Plain.Deep::t).toString();
        app(nn, Outer<String>.Plain.Deep::t).toString();
    }

    void inner(Outer<@Nullable String>.Inner<String> nble, Outer<String>.Inner<String> nn) {
        // :: error: (dereference.of.nullable)
        app(nble, Outer<@Nullable String>.Inner<String>::t).toString();
        app(nn, Outer<String>.Inner<String>::t).toString();
    }

    void wildcard(Outer<? extends @Nullable String>.Plain nble, Outer<? extends String>.Plain nn) {
        // :: error: (dereference.of.nullable)
        app(nble, Outer<? extends @Nullable String>.Plain::t).toString();
        app(nn, Outer<? extends String>.Plain::t).toString();
    }

    void inherited(Sub<Integer, @Nullable String> nble, Sub<Integer, String> nn) {
        // :: error: (dereference.of.nullable)
        app(nble.new Plain(), Sub<Integer, @Nullable String>.Plain::t).toString();
        app(nn.new Plain(), Sub<Integer, String>.Plain::t).toString();
    }

    void assignment() {
        Function<Outer<@Nullable String>.Plain, @Nullable String> ok =
                Outer<@Nullable String>.Plain::t;
        Function<Outer<String>.Plain, String> ok2 = Outer<String>.Plain::t;
        // :: error: (methodref.return.invalid)
        Function<Outer<@Nullable String>.Plain, String> bad = Outer<@Nullable String>.Plain::t;
    }
}
