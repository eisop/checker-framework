// A local variable whose type is a type variable with a @KeyForBottom lower bound keeps that lower
// bound.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

class EisopIssue2988<@KeyForBottom T> {
    T local(T p) {
        T r = p;
        return r;
    }

    T forEach(List<T> l, T p) {
        for (T x : l) {
            return x;
        }
        return p;
    }

    Supplier<T> lambda(T p) {
        return () -> {
            T r = p;
            return r;
        };
    }

    T conditional(boolean b, T p, T q) {
        T r = b ? p : q;
        return r;
    }

    T tryFinally(T p) {
        T r;
        try {
            r = p;
        } finally {
        }
        return r;
    }

    class Inner {
        T inner(T p) {
            T r = p;
            return r;
        }
    }

    static <@KeyForBottom U> U method(U p) {
        U r = p;
        return r;
    }

    static <@KeyForBottom U> Supplier<U> localClass(U p) {
        class L implements Supplier<U> {
            public U get() {
                U r = p;
                return r;
            }
        }
        return new L();
    }

    interface Id<@KeyForBottom X> {
        X id(X x);
    }

    // The dataflow analysis considers a catch block unreachable if its try block cannot throw the
    // exception, so a class in it does not get the store of the enclosing method.
    static <@KeyForBottom U> Object unreachableLocalClass() {
        try {
        } catch (RuntimeException e) {
            class L {
                U id(U x) {
                    U r = x;
                    return r;
                }
            }
            return new L();
        }
        return "";
    }

    static <@KeyForBottom U> Object unreachableAnonymousClass() {
        try {
        } catch (RuntimeException e) {
            return new Id<U>() {
                public U id(U x) {
                    U r = x;
                    return r;
                }
            };
        }
        return "";
    }

    static Map<String, Integer> m = new HashMap<>();

    static void use(@KeyFor("EisopIssue2988.m") String k) {
        @KeyFor("EisopIssue2988.m") String s = new EisopIssue2988<@KeyFor("EisopIssue2988.m") String>().local(k);
        s = EisopIssue2988.<@KeyFor("EisopIssue2988.m") String>method(k);
    }
}
