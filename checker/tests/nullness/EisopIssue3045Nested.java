// The type of a part of a dependent type annotation can be more specific at a call than in the
// declaration, because of an override with a more specific return type or because of type
// arguments. Then the enclosing expression can denote another member. Each expected
// `dereference.of.nullable` is a NullPointerException at run time.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

// The key methods call `next` on a new iterator, which is not a visible side effect.
@SuppressWarnings("purity.not.sideeffectfree.call")
class EisopIssue3045Nested {
    static class Parent {
        final Map<String, String> good = Collections.singletonMap("key", "value");

        @Pure
        final Map<String, String> map(Object o) {
            return good;
        }

        @Pure
        Object arg() {
            return "x";
        }

        @Pure
        Object arg(Object o) {
            return "x";
        }

        @Pure
        <T> T id(T t) {
            return t;
        }

        @Pure
        @SuppressWarnings("purity.not.deterministic.call")
        <T> List<T> list(T t) {
            return Arrays.asList(t);
        }

        // No subclass declares another method with this name.
        @Pure
        final Map<String, String> unambiguous(Object o) {
            return good;
        }
    }

    static class Middle extends Parent {
        final Map<String, String> bad = Collections.emptyMap();

        @Pure
        Map<String, String> map(String s) {
            return bad;
        }

        @Pure
        Map<String, String> map(List<String> s) {
            return bad;
        }

        @SideEffectFree
        @KeyFor("super.map(arg())") String key() {
            return super.map(arg()).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("super.map(arg(arg()))") String multiLevelKey() {
            return super.map(arg(arg())).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("super.map(id(#1))") String idKey(Object o) {
            return super.map(id(o)).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("super.map(list(#1))") String listKey(Object o) {
            return super.map(list(o)).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("super.map(arg(id(#1)))") String argOfIdKey(Object o) {
            return super.map(arg(id(o))).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("unambiguous(id(#1))") String unambiguousKey(Object o) {
            return unambiguous(id(o)).keySet().iterator().next();
        }

        void use(@KeyFor("super.map(arg())") String k) {
            super.map(arg()).get(k).toString();
        }
    }

    static class SelectsOther extends Middle {
        @Override
        @Pure
        String arg() {
            return "x";
        }

        @Override
        @Pure
        String arg(Object o) {
            return "x";
        }

        void result(SelectsOther other) {
            // :: error: (dereference.of.nullable)
            other.map(other.arg()).get(other.key()).toString();
        }

        void multiLevel(SelectsOther other) {
            // :: error: (dereference.of.nullable)
            other.map(other.arg(other.arg())).get(other.multiLevelKey()).toString();
        }

        void parameter(SelectsOther other, String k) {
            if (other.map(other.arg()).containsKey(k)) {
                // :: error: (expression.unparsable.type.invalid)
                // :: error: (argument.type.incompatible)
                other.use(k);
            }
        }

        // javac infers the type arguments of the nested call.
        void genericMethod(SelectsOther other, String s) {
            // :: error: (dereference.of.nullable)
            other.map(other.id(s)).get(other.idKey(s)).toString();
            // :: error: (dereference.of.nullable)
            other.map(other.list(s)).get(other.listKey(s)).toString();
            // :: error: (dereference.of.nullable)
            other.map(other.arg(other.id(s))).get(other.argOfIdKey(s)).toString();
            other.unambiguous(other.id(s)).get(other.unambiguousKey(s)).toString();
        }
    }

    // The return type is more specific, but selects the same overload.
    static class SelectsSame extends Middle {
        @Override
        @Pure
        Integer arg() {
            return 1;
        }

        void result(SelectsSame other) {
            other.map(other.arg()).get(other.key()).toString();
        }

        void parameter(SelectsSame other, String k) {
            if (other.map(other.arg()).containsKey(k)) {
                other.use(k);
            }
        }
    }

    static class Generic<T extends Object> {
        final Map<String, String> good = Collections.singletonMap("key", "value");
        final T field;

        Generic(T t) {
            field = t;
        }

        @Pure
        T arg() {
            return field;
        }

        @Pure
        Map<String, String> map(Object o) {
            return good;
        }

        @SideEffectFree
        @KeyFor("map(arg())") String callKey() {
            return map(arg()).keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("map(field)") String fieldKey() {
            return map(field).keySet().iterator().next();
        }
    }

    static class GenericSub<S extends Object> extends Generic<S> {
        final Map<String, String> bad = Collections.emptyMap();

        GenericSub(S s) {
            super(s);
        }

        @Pure
        Map<String, String> map(String s) {
            return bad;
        }
    }

    void typeArguments(GenericSub<String> strings, GenericSub<Integer> integers) {
        // :: error: (dereference.of.nullable)
        strings.map(strings.arg()).get(strings.callKey()).toString();
        // :: error: (dereference.of.nullable)
        strings.map(strings.field).get(strings.fieldKey()).toString();
        integers.map(integers.arg()).get(integers.callKey()).toString();
        integers.map(integers.field).get(integers.fieldKey()).toString();
    }

    static class Receiver {
        final Map<String, String> map = Collections.singletonMap("key", "value");
        final Map<String, String> same = Collections.singletonMap("key", "value");

        @Pure
        Map<String, String> call(Object o) {
            return map;
        }
    }

    static class ReceiverSub extends Receiver {
        final Map<String, String> map = Collections.emptyMap();

        @Pure
        Map<String, String> call(String s) {
            return map;
        }
    }

    static class Holder {
        final Receiver receiver = new Receiver();

        @Pure
        Receiver receiver() {
            return receiver;
        }

        @SideEffectFree
        @KeyFor("receiver().map") String fieldKey() {
            return receiver().map.keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("receiver().same") String sameKey() {
            return receiver().same.keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("receiver().call(\"x\")")
        String callKey() {
            return receiver().call("x").keySet().iterator().next();
        }
    }

    static class HolderSub extends Holder {
        final ReceiverSub sub = new ReceiverSub();

        @Override
        @Pure
        ReceiverSub receiver() {
            return sub;
        }
    }

    void nestedReceiver(HolderSub other) {
        // :: error: (dereference.of.nullable)
        other.receiver().map.get(other.fieldKey()).toString();
        // :: error: (dereference.of.nullable)
        other.receiver().call("x").get(other.callKey()).toString();
        other.receiver().same.get(other.sameKey()).toString();
    }

    // The types of the operands determine the type of an operation.
    static class Operations {
        final Map<String, String> good = Collections.singletonMap("key", "value");
        final Map<String, String> bad = Collections.emptyMap();

        @Pure
        Map<String, String> map(long l) {
            return good;
        }

        @Pure
        Map<String, String> map(int i) {
            return bad;
        }

        @SideEffectFree
        @KeyFor("map(#1 + 1)") String key(long l) {
            return map(l + 1).keySet().iterator().next();
        }

        void operand(int i, long l) {
            // :: error: (dereference.of.nullable)
            map(i + 1).get(key(i)).toString();
            map(l + 1).get(key(l)).toString();
        }
    }

    // The overload is only accessible in the class that declares it.
    static class PrivateOverload extends Parent {
        private final Map<String, String> bad = Collections.emptyMap();

        @Pure
        private Map<String, String> map(String s) {
            return bad;
        }

        @SideEffectFree
        @KeyFor("super.map(\"x\")")
        String key() {
            return super.map("x").keySet().iterator().next();
        }

        void result(PrivateOverload other) {
            // :: error: (dereference.of.nullable)
            other.map("x").get(other.key()).toString();
        }
    }

    // Neither method overrides the other, but an object has one implementation of both.
    interface First {
        @Pure
        Map<String, String> map(String s);

        @SideEffectFree
        @KeyFor("map(#1)") String key(String s);
    }

    interface Second {
        @Pure
        Map<String, String> map(String s);
    }

    interface Both extends First, Second {
        void use(String s, @KeyFor("map(#1)") String k);
    }

    void interfaces(Both both, String s) {
        both.map(s).get(both.key(s)).toString();
        both.use(s, both.key(s));
    }
}
