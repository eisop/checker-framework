// An inner class instance creation whose enclosing instance was itself created through an enclosing
// instance of a type variable or intersection type gets the type arguments of the bound of that
// type variable.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.io.Serializable;

@SuppressWarnings("unchecked") // javac types the nested instance creations as raw
public class EisopIssue2815 {
    static class Outer<V> {
        V f;

        Outer(V f) {
            this.f = f;
        }

        class Inner {
            class Deeper {
                V h;

                Deeper() {
                    h = f;
                }

                V dget() {
                    return f;
                }

                void dset(V v) {}
            }
        }
    }

    <U extends Outer<@Untainted String>> void untainted(U u, @Tainted String tainted) {
        @Untainted Object o1 = u.new Inner().new Deeper().dget();
        @Untainted Object o2 = u.new Inner().new Deeper().h;
        // :: error: (argument.type.incompatible)
        u.new Inner().new Deeper().dset(tainted);
        // :: error: (assignment.type.incompatible)
        u.new Inner().new Deeper().h = tainted;
    }

    <U extends Outer<@Tainted String>> void tainted(U u, @Tainted String tainted) {
        // :: error: (assignment.type.incompatible)
        @Untainted Object o1 = u.new Inner().new Deeper().dget();
        // :: error: (assignment.type.incompatible)
        @Untainted Object o2 = u.new Inner().new Deeper().h;
        u.new Inner().new Deeper().dset(tainted);
        u.new Inner().new Deeper().h = tainted;
    }

    <U extends Outer<@Untainted String> & Serializable> void intersection(
            U u, @Tainted String tainted) {
        @Untainted Object o = u.new Inner().new Deeper().dget();
        // :: error: (argument.type.incompatible)
        u.new Inner().new Deeper().dset(tainted);
    }
}
