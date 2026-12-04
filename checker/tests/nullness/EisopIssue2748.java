// A member type of a raw type, such as Outer.Inner, is raw, so its members have their erased types,
// also when a class extends it.

import org.checkerframework.checker.nullness.qual.Nullable;

@SuppressWarnings("rawtypes")
public class EisopIssue2748 {
    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V v) {
            f = v;
        }

        class Inner {
            V get() {
                return f;
            }
        }
    }

    static class Sub extends Outer<@Nullable String> {
        Sub() {
            super(null);
        }

        class S extends Outer.Inner {
            int t() {
                // :: error: (dereference.of.nullable)
                return get().hashCode();
            }
        }
    }

    int rawReceiver(Outer.Inner ri) {
        // :: error: (dereference.of.nullable)
        return ri.get().hashCode();
    }

    int parameterizedReceiver(Outer<String>.Inner ri) {
        return ri.get().hashCode();
    }
}
