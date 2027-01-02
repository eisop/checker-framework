// A `@KeyFor` annotation of a method called through `super` refers to a map in the declaration. A
// method of the subclass that overloads the method that names the map must not take its place.
// Calling `new Overloads().finalOverload()` or `new NestedOverloads().test()` dereferences null.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

// The key methods call `next` on a new iterator, which is not a visible side effect.
@SuppressWarnings("purity.not.sideeffectfree.call")
public class SuperCallKeyFor {
    static class Base {
        private final Map<String, String> good = Collections.singletonMap("key", "value");

        @Pure
        final Map<String, String> map(Object o) {
            return good;
        }

        @Pure
        Map<String, String> vmap(Object o) {
            return good;
        }

        @SideEffectFree
        @KeyFor("map(\"x\")")
        String key() {
            return map("x").keySet().iterator().next();
        }

        @SideEffectFree
        @KeyFor("vmap(\"x\")")
        String vkey() {
            return vmap("x").keySet().iterator().next();
        }
    }

    static class Overloads extends Base {
        private final Map<String, String> bad = Collections.emptyMap();

        @Pure
        Map<String, String> map(String s) {
            return bad;
        }

        @Pure
        Map<String, String> vmap(String s) {
            return bad;
        }

        void finalOverload() {
            // :: error: (dereference.of.nullable)
            map("x").get(super.key()).toString();
            super.map("x").get(super.key()).toString();
        }

        void virtualOverload() {
            // :: error: (dereference.of.nullable)
            vmap("x").get(super.vkey()).toString();
            // The key is for the map of a dynamically dispatched call, which `super.vmap` is not.
            // :: error: (dereference.of.nullable)
            super.vmap("x").get(super.vkey()).toString();
        }
    }

    static class NoOverloads extends Base {
        void test() {
            super.map("x").get(super.key()).toString();
            vmap("x").get(super.vkey()).toString();
            this.vmap("x").get(super.vkey()).toString();
        }
    }

    // A type argument of a result is a requirement of the list: an element that is added must be a
    // key for the map of the declaration.
    static class NestedBase {
        private final Map<String, String> good = Collections.singletonMap("key", "value");

        private final List<@KeyFor("map(\"x\")") String> keys = new ArrayList<>();

        @Pure
        Map<String, String> map(Object o) {
            return good;
        }

        List<@KeyFor("map(\"x\")") String> keys() {
            return keys;
        }

        void use() {
            for (@KeyFor("map(\"x\")") String key : keys) {
                map("x").get(key).toString();
            }
        }
    }

    static class NestedOverloads extends NestedBase {
        private final Map<String, String> bad = Collections.emptyMap();

        @Pure
        Map<String, String> map(String s) {
            return bad;
        }

        void test() {
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.keys().add("missing");
            use();
        }
    }

    static class NestedNoOverloads extends NestedBase {
        void test() {
            // :: error: (argument.type.incompatible)
            super.keys().add("missing");
            super.keys().add(super.keys().get(0));
        }
    }
}
