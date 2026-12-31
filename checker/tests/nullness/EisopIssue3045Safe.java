// The string of a dependent type annotation denotes the called method, because it selects the same
// overload as the call does at the same place. None of these calls is an error.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.Collections;
import java.util.Map;

// The key methods call `next` on a new iterator, which is not a visible side effect.
@SuppressWarnings("purity.not.sideeffectfree.call")
class EisopIssue3045Safe {
    static final Map<String, String> map = Collections.singletonMap("key", "value");

    // Private overloads are only accessible within the class.
    @Pure
    private Map<String, String> privateMap(Object o) {
        return map;
    }

    @Pure
    private Map<String, String> privateMap(String s) {
        return map;
    }

    @Pure
    private Map<String, String> oneIsPrivate(String s) {
        return map;
    }

    @Pure
    Map<String, String> oneIsPrivate(Object o) {
        return map;
    }

    void accessibility(String s, Object o) {
        for (String k : privateMap(s).keySet()) {
            privateMap(s).get(k).toString();
        }
        for (String k : privateMap(o).keySet()) {
            privateMap(o).get(k).toString();
        }
        for (String k : oneIsPrivate(s).keySet()) {
            oneIsPrivate(s).get(k).toString();
        }
        for (String k : oneIsPrivate(o).keySet()) {
            oneIsPrivate(o).get(k).toString();
        }
        Runnable r =
                () -> {
                    for (String k : privateMap(s).keySet()) {
                        privateMap(s).get(k).toString();
                    }
                };
    }

    class Inner {
        void enclosingInstance(String s) {
            for (String k : privateMap(s).keySet()) {
                privateMap(s).get(k).toString();
            }
        }
    }

    // A method that is applicable without boxing or unboxing is preferred.
    @Pure
    Map<String, String> boxed(Object o) {
        return map;
    }

    @Pure
    Map<String, String> boxed(int i) {
        return map;
    }

    @Pure
    Map<String, String> primitive(long l) {
        return map;
    }

    @Pure
    Map<String, String> primitive(Integer i) {
        return map;
    }

    @SideEffectFree
    @KeyFor("boxed(#1)") String boxedKey(Integer i) {
        return boxed(i).keySet().iterator().next();
    }

    void boxing(Integer boxedInt, int i) {
        for (String k : boxed(boxedInt).keySet()) {
            boxed(boxedInt).get(k).toString();
        }
        for (String k : primitive(i).keySet()) {
            primitive(i).get(k).toString();
        }
        boxed(boxedInt).get(boxedKey(boxedInt)).toString();
    }

    static class Holder<T extends Object> {
        final T field;

        Holder(T t) {
            field = t;
        }

        @Pure
        T get() {
            return field;
        }
    }

    @Pure
    Map<String, String> lookup(Object o) {
        return map;
    }

    void wildcards(Holder<? extends CharSequence> upper, Holder<?> unbounded) {
        for (String k : lookup(upper.get()).keySet()) {
            lookup(upper.get()).get(k).toString();
        }
        for (String k : lookup(upper.field).keySet()) {
            lookup(upper.field).get(k).toString();
        }
        for (String k : lookup(unbounded.get()).keySet()) {
            lookup(unbounded.get()).get(k).toString();
        }
    }
}
