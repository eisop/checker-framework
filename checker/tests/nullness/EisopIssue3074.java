// `Outer.this` in the type of a field of an inner class is the enclosing instance of the receiver
// of a field access, also if the inner class extends the outer class. For a receiver that is not a
// `this` reference, that enclosing instance cannot be named.

import org.checkerframework.checker.nullness.qual.KeyFor;

import java.util.HashMap;
import java.util.Map;

public class EisopIssue3074 {
    Map<String, Integer> map = new HashMap<>();

    class Inner extends EisopIssue3074 {
        @KeyFor("EisopIssue3074.this.map") String key;

        Inner(@KeyFor("EisopIssue3074.this.map") String k) {
            this.key = k;
        }

        void ownKey() {
            EisopIssue3074.this.map.get(this.key).toString();
            EisopIssue3074.this.map.get(key).toString();
        }

        void otherKey(Inner other) {
            // :: error: (dereference.of.nullable)
            EisopIssue3074.this.map.get(other.key).toString();
            // :: error: (dereference.of.nullable)
            other.map.get(other.key).toString();
        }
    }

    // The inner class does not extend the outer class.
    class Plain {
        @KeyFor("EisopIssue3074.this.map") String key;

        Plain(@KeyFor("EisopIssue3074.this.map") String k) {
            this.key = k;
        }

        void ownKey() {
            EisopIssue3074.this.map.get(this.key).toString();
        }
    }

    // `super.key` is the field of `this`.
    class Sub extends Inner {
        Sub(@KeyFor("EisopIssue3074.this.map") String k) {
            super(k);
        }

        void ownKey() {
            EisopIssue3074.this.map.get(super.key).toString();
        }
    }

    static void client(Inner i) {
        // :: error: (dereference.of.nullable)
        i.map.get(i.key).toString();
        // :: error: (assignment.type.incompatible)
        @KeyFor("i.map") String k = i.key;
    }

    void outer(Inner i, Plain p) {
        // :: error: (dereference.of.nullable)
        map.get(i.key).toString();
        // :: error: (dereference.of.nullable)
        map.get(p.key).toString();
    }

    public static void main(String[] args) {
        EisopIssue3074 o = new EisopIssue3074();
        o.map.put("a", 1);
        @SuppressWarnings("keyfor")
        Inner i = o.new Inner("a");
        client(i);
    }
}
