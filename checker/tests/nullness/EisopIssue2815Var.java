// @below-java10-jdk-skip-test
// As EisopIssue2815.java, with the enclosing instances in local variables declared with `var`.

import org.checkerframework.checker.nullness.qual.Nullable;

@SuppressWarnings("unchecked") // javac types the nested instance creations as raw
public class EisopIssue2815Var {
    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V f) {
            this.f = f;
        }

        class Inner {
            class Deeper {
                V dget() {
                    return f;
                }

                void dset(V v) {}

                class Deepest {
                    V zget() {
                        return f;
                    }
                }
            }
        }
    }

    <U extends Outer<String>> void nonNull(U u) {
        var inner = u.new Inner();
        inner.new Deeper().dget().hashCode();
        var deeper = u.new Inner().new Deeper();
        deeper.dget().hashCode();
        deeper.new Deepest().zget().hashCode();
        // :: error: (argument.type.incompatible)
        deeper.dset(null);
    }

    <U extends Outer<@Nullable String>> void nullable(U u) {
        var inner = u.new Inner();
        // :: error: (dereference.of.nullable)
        inner.new Deeper().dget().hashCode();
        var deeper = u.new Inner().new Deeper();
        // :: error: (dereference.of.nullable)
        deeper.dget().hashCode();
        // :: error: (dereference.of.nullable)
        deeper.new Deepest().zget().hashCode();
        deeper.dset(null);
    }
}
