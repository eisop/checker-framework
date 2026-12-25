// An assignment to a static field affects every access to it, also through a class or an instance
// whose type is unrelated.

import org.checkerframework.checker.nullness.qual.Nullable;

class EisopIssue3126<T> {
    static @Nullable String f = "";

    static @Nullable String other = "";

    @Nullable String instanceField = "";

    static class SubString extends EisopIssue3126<String> {}

    static class SubInteger extends EisopIssue3126<Integer> {}

    void typeArguments(EisopIssue3126<Integer> r) {
        if (f != null) {
            SubString.f = null;
            // :: error: (dereference.of.nullable)
            f.toString();
        }
        if (f != null) {
            r.f = null;
            // :: error: (dereference.of.nullable)
            f.toString();
        }
        if (r.f != null) {
            f = null;
            // :: error: (dereference.of.nullable)
            r.f.toString();
        }
    }

    static void siblings() {
        if (SubString.f != null) {
            SubInteger.f = null;
            // :: error: (dereference.of.nullable)
            SubString.f.toString();
        }
    }

    static void instances(SubString s, SubInteger i) {
        if (s.f != null) {
            i.f = null;
            // :: error: (dereference.of.nullable)
            s.f.toString();
        }
    }

    static void loop() {
        if (SubString.f != null) {
            for (int i = 0; i < 2; i++) {
                // :: error: (dereference.of.nullable)
                SubString.f.toString();
                SubInteger.f = null;
            }
        }
    }

    static void conditional(boolean b) {
        if (SubString.f != null) {
            if (b) {
                SubInteger.f = null;
            }
            // :: error: (dereference.of.nullable)
            SubString.f.toString();
        }
    }

    static class Plain {
        static @Nullable Node node;
    }

    static class Node {
        @Nullable String value;
    }

    static class Plain1 extends Plain {}

    static class Plain2 extends Plain {}

    // The field is part of the receiver of another access.
    static void receiver(Node n) {
        if (Plain1.node != null && Plain1.node.value != null) {
            Plain2.node = n;
            // :: error: (dereference.of.nullable)
            Plain1.node.value.toString();
        }
    }

    static void nonNullValue() {
        if (SubString.f != null) {
            SubInteger.f = "a";
            SubString.f.toString();
        }
    }

    static void otherField() {
        if (SubString.f != null) {
            SubInteger.other = null;
            SubString.f.toString();
        }
    }

    // Two instances of unrelated types cannot be the same object.
    void instanceField(EisopIssue3126<String> a, SubInteger b) {
        if (a.instanceField != null) {
            b.instanceField = null;
            a.instanceField.toString();
        }
    }
}
