// A member type of a raw type, such as Outer.Inner, is raw, so its members have their erased types,
// also when a class extends it.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2748 {
    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V v) {
            f = v;
        }

        class Inner {
            V g = f;

            V get() {
                return f;
            }

            class Deep {
                V get() {
                    return f;
                }
            }
        }

        class WithConstructor {
            WithConstructor(List<String> l) {}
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

    int rawField(Outer.Inner ri) {
        // :: error: (dereference.of.nullable)
        return ri.g.hashCode();
    }

    int rawDeep(Outer.Inner.Deep rd) {
        // :: error: (dereference.of.nullable)
        return rd.get().hashCode();
    }

    int parameterizedReceiver(Outer<String>.Inner ri) {
        return ri.get().hashCode();
    }

    // The constructor of a member type of a raw type has its erased type, also for an anonymous
    // class.
    void rawConstructor(Outer o, List<@Nullable String> l) {
        o.new WithConstructor(l);
        o.new WithConstructor(l) {};
    }
}
