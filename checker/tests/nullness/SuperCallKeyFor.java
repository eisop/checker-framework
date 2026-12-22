// A `@KeyFor` annotation of a method called through `super` refers to a map in the declaration. A
// method of the subclass that overloads the method that names the map must not take its place.
// Calling `new Overloads().finalOverload()` dereferences null.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;

import java.util.Collections;
import java.util.Map;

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

        @KeyFor("map(\"x\")")
        String key() {
            return map("x").keySet().iterator().next();
        }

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
}
