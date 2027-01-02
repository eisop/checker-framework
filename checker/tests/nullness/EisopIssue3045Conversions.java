// An invocation converts an argument to the type of the formal parameter. A dependent type
// annotation or a contract at the invocation is about the unconverted argument. If the conversion
// can change the value of the enclosing expression, it cannot be expressed there. Each expected
// `dereference.of.nullable` is a NullPointerException at run time, except for a primitive value
// that is boxed again for each call: whether the callee distinguishes the objects is not known.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.Collections;
import java.util.Map;

// The key methods call `next` on a new iterator, which is not a visible side effect.
@SuppressWarnings("purity.not.sideeffectfree.call")
class EisopIssue3045Conversions {
    static class BParent {
        private final Map<String, String> good = Collections.singletonMap("key", "value");
        private final Map<String, String> bad = Collections.emptyMap();

        @Pure
        final Map<String, String> map(Object n) {
            return n instanceof Integer ? bad : good;
        }
    }

    // In `key`, a `long` is boxed to a `Long`.
    static class Boxing extends BParent {
        @SideEffectFree
        @KeyFor("super.map(#1)") String key(long n) {
            return super.map(n).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("this.map(#1)") String thisKey(long n) {
            return this.map(n).keySet().iterator().next();
        }

        void use(long n, @KeyFor("super.map(#1)") String k) {
            // A primitive value is boxed again for each call.
            // :: error: (dereference.of.nullable)
            super.map(n).get(k).toString();
        }

        void test(Boxing other, int i) {
            // :: error: (dereference.of.nullable)
            other.map(i).get(other.key(i)).toString();
            // :: error: (dereference.of.nullable)
            other.map(i).get(other.thisKey(i)).toString();
            // :: error: (dereference.of.nullable)
            map(i).get(key(i)).toString();
            // :: error: (dereference.of.nullable)
            super.map(i).get(this.key(i)).toString();
        }

        void unboxing(Boxing other, Integer i) {
            // :: error: (dereference.of.nullable)
            other.map(i).get(other.key(i)).toString();
        }

        void parameter(Boxing other, int i, String k) {
            if (other.map(i).containsKey(k)) {
                // :: error: (expression.unparsable.type.invalid)
                // :: error: (argument.type.incompatible)
                other.use(i, k);
            }
        }

        void sameType(Boxing other, long n, String k) {
            // A primitive value is boxed again for each call.
            // :: error: (dereference.of.nullable)
            other.map(n).get(other.key(n)).toString();
            if (other.map(n).containsKey(k)) {
                // A primitive value is boxed again for each call.
                // :: error: (argument.type.incompatible)
                other.use(n, k);
            }
        }
    }

    // In `key`, the argument is unboxed and boxed again, so `map` gets another reference.
    static class Identity {
        static final Long token = Long.valueOf(1000L);

        private final Map<String, String> good = Collections.singletonMap("key", "value");
        private final Map<String, String> bad = Collections.singletonMap("other", "value");

        @Pure
        final Map<String, String> map(Object n) {
            return n == token ? bad : good;
        }

        @Pure
        final Map<String, String> arrayMap(Object[] array) {
            return array[0] == token ? bad : good;
        }

        @Pure
        final Map<String, String> varargsMap(Object... array) {
            return array[0] == token ? bad : good;
        }

        @Pure
        final Map<String, String> primitiveMap(long n) {
            return good;
        }

        @SideEffectFree
        @KeyFor("map(#1)") String key(long n) {
            return map(n).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("arrayMap(new Object[] {#1})") String arrayKey(long n) {
            return arrayMap(new Object[] {n}).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("varargsMap(#1)") String varargsKey(long n) {
            return varargsMap(n).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("map(#1)") String referenceKey(Object n) {
            return map(n).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("primitiveMap(#1)") String primitiveKey(long n) {
            return primitiveMap(n).keySet().iterator().next();
        }

        void use(long n, @KeyFor("map(#1)") String k) {
            // A primitive value is boxed again for each call.
            // :: error: (dereference.of.nullable)
            map(n).get(k).toString();
        }

        @Pure
        @Nullable Object get(Object n) {
            return n == token ? null : n;
        }

        @EnsuresNonNull("get(#1)")
        // `n` is boxed again for each call.
        // :: error: (contracts.postcondition.not.satisfied)
        void ensure(long n) {
            if (get(n) == null) {
                throw new Error();
            }
        }

        void test(Identity other, Long i) {
            // :: error: (dereference.of.nullable)
            other.map(i).get(other.key(i)).toString();
        }

        void array(Identity other, Long i) {
            // :: error: (dereference.of.nullable)
            other.arrayMap(new Object[] {i}).get(other.arrayKey(i)).toString();
        }

        void varargs(Identity other, Long i) {
            // :: error: (dereference.of.nullable)
            other.varargsMap(i).get(other.varargsKey(i)).toString();
        }

        void parameter(Identity other, Long i, String k) {
            if (other.map(i).containsKey(k)) {
                // :: error: (expression.unparsable.type.invalid)
                // :: error: (argument.type.incompatible)
                other.use(i, k);
            }
        }

        void contract(Long i) {
            ensure(i);
            // :: error: (dereference.of.nullable)
            get(i).toString();
        }

        // Without unboxing, `map` gets the same reference.
        void reference(Identity other, Long i) {
            other.map(i).get(other.referenceKey(i)).toString();
        }

        // A primitive value has no identity.
        void primitive(Identity other, Long i) {
            other.primitiveMap(i).get(other.primitiveKey(i)).toString();
        }
    }

    static class SuperIdentityParent {
        static final Long token = Long.valueOf(1000L);

        private final Map<String, String> good = Collections.singletonMap("key", "value");
        private final Map<String, String> bad = Collections.emptyMap();

        @Pure
        final Map<String, String> map(Object n) {
            return n == token ? bad : good;
        }
    }

    static class SuperIdentity extends SuperIdentityParent {
        @SideEffectFree
        @KeyFor("super.map(#1)") String key(long n) {
            return super.map(n).keySet().iterator().next();
        }

        void test(SuperIdentity other, Long i) {
            // :: error: (dereference.of.nullable)
            other.map(i).get(other.key(i)).toString();
        }
    }

    static class WParent {
        private final Map<String, String> good = Collections.singletonMap("key", "value");
        private final Map<String, String> bad = Collections.emptyMap();

        @Pure
        final Map<String, String> map(long n) {
            return n < 0 ? bad : good;
        }

        @Pure
        final Map<String, String> isNegative(boolean b) {
            return b ? bad : good;
        }

        @Pure
        final Map<String, String> precise(double d) {
            return d == 16777217d ? bad : good;
        }
    }

    // In `key`, the operation is evaluated in `long`, and does not overflow.
    static class Width extends WParent {
        @SideEffectFree
        @KeyFor("super.map(#1 + 1)") String key(long n) {
            return super.map(n + 1).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("map(-#1)") String negatedKey(long n) {
            return map(-n).keySet().iterator().next();
        }

        // The type of the comparison is always `boolean`.
        @SideEffectFree
        @KeyFor("isNegative(#1 + 1 < 0)") String comparisonKey(long n) {
            return isNegative(n + 1 < 0).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("map(#1)") String forwardedKey(long n) {
            return map(n).keySet().iterator().next();
        }

        // The conversion of an `int` to `float` rounds; that to `double` does not.
        @SideEffectFree
        @KeyFor("precise(#1)") String floatKey(float f) {
            return precise(f).keySet().iterator().next();
        }

        void test(Width other, int i) {
            // :: error: (dereference.of.nullable)
            other.map(i + 1).get(other.key(i)).toString();
            // :: error: (dereference.of.nullable)
            other.map(-i).get(other.negatedKey(i)).toString();
            // :: error: (dereference.of.nullable)
            other.isNegative(i + 1 < 0).get(other.comparisonKey(i)).toString();
            // :: error: (dereference.of.nullable)
            other.precise(i).get(other.floatKey(i)).toString();
        }

        void sameType(Width other, long n, float f) {
            other.map(n + 1).get(other.key(n)).toString();
            other.isNegative(n + 1 < 0).get(other.comparisonKey(n)).toString();
            other.precise(f).get(other.floatKey(f)).toString();
        }

        // The value is the same.
        void forwarded(Width other, int i, Integer boxed) {
            other.map(i).get(other.forwardedKey(i)).toString();
            other.map(boxed).get(other.forwardedKey(boxed)).toString();
        }
    }

    // `==` compares two `int`s, but the references of two `Integer`s.
    static class Equality {
        private final Map<String, String> good = Collections.singletonMap("key", "value");
        private final Map<String, String> bad = Collections.emptyMap();

        @Pure
        final Map<String, String> map(boolean b) {
            return b ? good : bad;
        }

        @SideEffectFree
        @KeyFor("map(#1 == #2)") String key(int i, int j) {
            return map(i == j).keySet().iterator().next();
        }
    }

    void equality(Equality other, Integer i, Integer j, int k, int l) {
        // :: error: (dereference.of.nullable)
        other.map(i == j).get(other.key(i, j)).toString();
        other.map(k == l).get(other.key(k, l)).toString();
    }

    // Subtyping and boxing keep the value.
    static class Reference {
        private final Map<String, String> map = Collections.singletonMap("key", "value");

        @Pure
        Map<String, String> map(Object o) {
            return map;
        }

        @SideEffectFree
        @KeyFor("map(#1)") String key(Object o) {
            return map(o).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("map(\"a\" + #1)")
        String concatenationKey(Object o) {
            return map("a" + o).keySet().iterator().next();
        }

        void test(Reference other, String s, int i, Integer boxed) {
            other.map(s).get(other.key(s)).toString();
            // A primitive value is boxed again for each call.
            // :: error: (dereference.of.nullable)
            other.map(i).get(other.key(i)).toString();
            other.map(boxed).get(other.key(boxed)).toString();
            other.map("a" + s).get(other.concatenationKey(s)).toString();
        }
    }

    static class Contract {
        @Pure
        @Nullable Object boxed(Object n) {
            return n instanceof Integer ? null : n;
        }

        @Pure
        @Nullable Object sum(long n) {
            return n < 0 ? null : "x";
        }

        @EnsuresNonNull("boxed(#1)")
        // `n` is boxed again for each call.
        // :: error: (contracts.postcondition.not.satisfied)
        void ensureBoxed(long n) {
            if (boxed(n) == null) {
                throw new Error();
            }
        }

        @EnsuresNonNull("sum(#1 + 1)")
        void ensureSum(long n) {
            if (sum(n + 1) == null) {
                throw new Error();
            }
        }

        @EnsuresNonNull("sum(#1)")
        void ensureForwarded(long n) {
            if (sum(n) == null) {
                throw new Error();
            }
        }

        void converted(int i) {
            ensureBoxed(i);
            // :: error: (dereference.of.nullable)
            boxed(i).toString();
            ensureSum(i);
            // :: error: (dereference.of.nullable)
            sum(i + 1).toString();
        }

        void safe(long n, int i) {
            ensureBoxed(n);
            // A primitive value is boxed again for each call.
            // :: error: (dereference.of.nullable)
            boxed(n).toString();
            ensureSum(n);
            sum(n + 1).toString();
            ensureForwarded(i);
            sum(i).toString();
        }
    }
}
