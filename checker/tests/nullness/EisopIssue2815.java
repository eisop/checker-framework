// An inner class instance creation whose enclosing instance was itself created through an enclosing
// instance of a type variable or intersection type, as in `u.new Inner().new Deeper()`, gets the
// type arguments of the bound of that type variable. javac's type of such a creation is a member
// type of a raw type.
// EisopIssue2815Var.java has the enclosing instances in a local variable declared with `var`.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;
import java.util.function.Supplier;

@SuppressWarnings("unchecked") // javac types the nested instance creations as raw
public class EisopIssue2815 {
    static class Base<W extends @Nullable Object> {
        W w;

        Base(W w) {
            this.w = w;
        }

        W bget() {
            return w;
        }
    }

    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V f) {
            this.f = f;
        }

        class Inner {
            class Deeper extends Base<V> {
                V h;

                Deeper() {
                    super(f);
                    h = f;
                }

                Deeper(V v) {
                    super(v);
                    h = v;
                }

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

            class GDeeper<X extends @Nullable Object> {
                V gget() {
                    return f;
                }
            }

            Deeper make() {
                return new Deeper();
            }

            Deeper makeQualified() {
                return this.new Deeper();
            }
        }

        class SubInner extends Inner {}
    }

    static class SubNonNull extends Outer<String> {
        SubNonNull() {
            super("");
        }
    }

    static class SubNullable extends Outer<@Nullable String> {
        SubNullable() {
            super(null);
        }
    }

    @SuppressWarnings("rawtypes")
    static class SubRaw extends Outer {
        SubRaw() {
            super("");
        }
    }

    <U extends Outer<String>> void nonNull(U u) {
        u.new Inner().new Deeper().dget().hashCode();
        u.new Inner().new Deeper().h.hashCode();
        u.new Inner().new Deeper().bget().hashCode();
        u.new Inner().new Deeper().w.hashCode();
        u.new Inner().new Deeper("").dget().hashCode();
        (u.new Inner()).new Deeper().dget().hashCode();
        u.new Inner().new Deeper().new Deepest().zget().hashCode();
        u.new Inner().make().dget().hashCode();
        u.new Inner().makeQualified().dget().hashCode();
        u.new SubInner().new Deeper().dget().hashCode();
        // :: error: (argument.type.incompatible)
        u.new Inner().new Deeper(null);
        // :: error: (argument.type.incompatible)
        u.new Inner().new Deeper().dset(null);
        // :: error: (assignment.type.incompatible)
        u.new Inner().new Deeper().h = null;
        // :: error: (assignment.type.incompatible)
        u.new Inner().new Deeper().w = null;
    }

    <U extends Outer<@Nullable String>> void nullable(U u) {
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().dget().hashCode();
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().h.hashCode();
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().bget().hashCode();
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().w.hashCode();
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().new Deepest().zget().hashCode();
        // :: error: (dereference.of.nullable)
        u.new Inner().make().dget().hashCode();
        // :: error: (dereference.of.nullable)
        u.new SubInner().new Deeper().dget().hashCode();
        u.new Inner().new Deeper(null);
        u.new Inner().new Deeper().dset(null);
        u.new Inner().new Deeper().h = null;
        u.new Inner().new Deeper().w = null;
    }

    <U extends Outer<String> & Serializable> void intersectionNonNull(U u) {
        u.new Inner().new Deeper().dget().hashCode();
        u.new Inner().new Deeper().new Deepest().zget().hashCode();
        // :: error: (argument.type.incompatible)
        u.new Inner().new Deeper().dset(null);
    }

    <U extends Outer<@Nullable String> & Serializable> void intersectionNullable(U u) {
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().dget().hashCode();
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().new Deepest().zget().hashCode();
        u.new Inner().new Deeper().dset(null);
    }

    <U extends Outer<String>, T extends U> void nestedNonNull(T t) {
        t.new Inner().new Deeper().dget().hashCode();
    }

    <U extends Outer<@Nullable String>, T extends U> void nestedNullable(T t) {
        // :: error: (dereference.of.nullable)
        t.new Inner().new Deeper().dget().hashCode();
    }

    <U extends SubNonNull> void subclassNonNull(U u) {
        u.new Inner().new Deeper().dget().hashCode();
        u.new SubInner().new Deeper().dget().hashCode();
    }

    <U extends SubNullable> void subclassNullable(U u) {
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().dget().hashCode();
        // :: error: (dereference.of.nullable)
        u.new SubInner().new Deeper().dget().hashCode();
    }

    <U extends Outer<? extends String>> void wildcardBoundNonNull(U u) {
        u.new Inner().new Deeper().dget().hashCode();
    }

    <U extends Outer<? extends @Nullable String>> void wildcardBoundNullable(U u) {
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().dget().hashCode();
    }

    // The type of the enclosing instance is a captured type, which javac handles.
    void wildcard(Outer<? extends String> nonNull, Outer<? extends @Nullable String> nullable) {
        nonNull.new Inner().new Deeper().dget().hashCode();
        // :: error: (dereference.of.nullable)
        nullable.new Inner().new Deeper().dget().hashCode();
    }

    void declared(Outer<String> nonNull, Outer<@Nullable String> nullable) {
        nonNull.new Inner().new Deeper().dget().hashCode();
        // :: error: (dereference.of.nullable)
        nullable.new Inner().new Deeper().dget().hashCode();
    }

    // The members of a raw type are erased.
    @SuppressWarnings("rawtypes")
    <U extends Outer, S extends SubRaw> void raw(U u, S s) {
        // :: error: (dereference.of.nullable)
        u.new Inner().new Deeper().dget().hashCode();
        // :: error: (dereference.of.nullable)
        s.new Inner().new Deeper().dget().hashCode();
        u.new Inner().new Deeper().dset(null);
    }

    // A generic class cannot have type arguments in such a creation, so it is raw.
    @SuppressWarnings("rawtypes")
    <U extends Outer<String>> void rawGeneric(U u) {
        // :: error: (dereference.of.nullable)
        u.new Inner().new GDeeper().gget().hashCode();
    }

    <U extends Outer<String>> void assignments(U u) {
        Outer<String>.Inner.Deeper d1 = u.new Inner().new Deeper();
        // :: error: (assignment.type.incompatible)
        Outer<@Nullable String>.Inner.Deeper d2 = u.new Inner().new Deeper();
        Outer<String>.Inner.Deeper.Deepest z1 = u.new Inner().new Deeper().new Deepest();
        // :: error: (assignment.type.incompatible)
        Outer<@Nullable String>.Inner.Deeper.Deepest z2 = u.new Inner().new Deeper().new Deepest();
    }

    <U extends Outer<String>> Outer<String>.Inner.Deeper returnNonNull(U u) {
        return u.new Inner().new Deeper();
    }

    <U extends Outer<String>> Outer<@Nullable String>.Inner.Deeper returnNullable(U u) {
        // :: error: (return.type.incompatible)
        return u.new Inner().new Deeper();
    }

    <U extends Outer<String>> void functionalNonNull(U u) {
        Supplier<Object> methodRef = u.new Inner().new Deeper()::dget;
        Supplier<Object> lambda = () -> u.new Inner().new Deeper().dget();
    }

    <U extends Outer<@Nullable String>> void functionalNullable(U u) {
        // :: error: (methodref.return.invalid)
        Supplier<Object> methodRef = u.new Inner().new Deeper()::dget;
        // :: error: (return.type.incompatible)
        Supplier<Object> lambda = () -> u.new Inner().new Deeper().dget();
    }
}
