// The type of a field that is accessed without a receiver names members of the class that declares
// the field. A subclass can hide or overload them. Each expected error is a NullPointerException at
// run time.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;

import java.util.Collections;
import java.util.Map;

class EisopIssue3106 {
    static class Base {
        final Map<String, String> map = Collections.singletonMap("key", "value");
        final Map<String, String> notHidden = Collections.singletonMap("key", "value");
        final @KeyFor("this.map") String k = map.keySet().iterator().next();
        final @KeyFor("map") String unqualified = map.keySet().iterator().next();
        final @KeyFor("notHidden") String k2 = notHidden.keySet().iterator().next();

        @SuppressWarnings("nullness:initialization.method.invocation.invalid")
        final @KeyFor("get(\"x\")") String k3 = get("x").keySet().iterator().next();

        @SuppressWarnings("nullness:initialization.method.invocation.invalid")
        final @KeyFor("single(\"x\")") String k4 = single("x").keySet().iterator().next();

        @Pure
        final Map<String, String> get(Object o) {
            return map;
        }

        @Pure
        final Map<String, String> single(Object o) {
            return map;
        }

        void sameClass() {
            map.get(k).toString();
            map.get(unqualified).toString();
            this.map.get(k).toString();
            notHidden.get(k2).toString();
            get("x").get(k3).toString();
        }
    }

    static class Sub extends Base {
        final Map<String, String> map = Collections.emptyMap();

        @Pure
        final Map<String, String> get(String s) {
            return map;
        }

        void hiddenField() {
            // :: error: (dereference.of.nullable)
            map.get(k).toString();
            // :: error: (dereference.of.nullable)
            map.get(unqualified).toString();
        }

        void explicitThis() {
            // :: error: (dereference.of.nullable)
            this.map.get(k).toString();
        }

        void explicitSuper() {
            // :: error: (dereference.of.nullable)
            map.get(super.k).toString();
        }

        void overloadedMethod() {
            // :: error: (dereference.of.nullable)
            get("x").get(k3).toString();
        }

        void sameMember() {
            notHidden.get(k2).toString();
            single("x").get(k4).toString();
        }
    }

    static class SubSub extends Sub {
        void hiddenField() {
            // :: error: (dereference.of.nullable)
            map.get(k).toString();
            notHidden.get(k2).toString();
        }

        Runnable lambda() {
            return () -> {
                // :: error: (dereference.of.nullable)
                map.get(k).toString();
                notHidden.get(k2).toString();
            };
        }
    }
}
