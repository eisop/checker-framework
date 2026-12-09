// A type that names the member class Inner through a class that inherits it. The type arguments of
// the class that declares Inner are those that the written type passes to it; the written type
// arguments are checked against the bounds of the classes that the type names.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

public class EisopIssue2820 {
    static class Super<T> {
        class Inner {
            T t;

            Inner(T t) {
                this.t = t;
            }
        }
    }

    static class Outer<X> {
        class Sub<B> extends Super<B> {}
    }

    static class Flat<B> extends Super<B> {}

    static class Bounded<X extends Object> {
        class Sub<B extends Object> extends Super<B> {}
    }

    static class Top<A> {
        class Base<T> {
            class Inner {
                T t;
                A a;

                Inner(T t, A a) {
                    this.t = t;
                    this.a = a;
                }
            }
        }

        class Sub<B> extends Base<B> {}

        class OtherTop<B> extends Top<B>.Base<A> {
            OtherTop(Top<B> top) {
                top.super();
            }
        }
    }

    void superIsStatic(Super<@Nullable String>.Inner nble, Super<String>.Inner nn) {
        Outer<String>.Sub<@Nullable String>.Inner l1 = nble;
        // :: error: (assignment.type.incompatible)
        Outer<String>.Sub<String>.Inner l2 = nble;
        Outer<String>.Sub<String>.Inner l3 = nn;
        // :: error: (assignment.type.incompatible)
        Outer<String>.Sub<@Nullable String>.Inner l4 = nn;
        // The type argument of Outer is not one of Super.
        Outer<@Nullable String>.Sub<String>.Inner l5 = nn;
        // :: error: (dereference.of.nullable)
        l1.t.toString();
        l3.t.toString();
        l5.t.toString();
        nble = l1;
        // :: error: (assignment.type.incompatible)
        nble = l3;
        nn = l3;
        // :: error: (assignment.type.incompatible)
        nn = l1;
    }

    void subclassIsNotInner(Super<@Nullable String>.Inner nble, Super<String>.Inner nn) {
        Flat<@Nullable String>.Inner l1 = nble;
        // :: error: (assignment.type.incompatible)
        Flat<String>.Inner l2 = nble;
        Flat<String>.Inner l3 = nn;
        // :: error: (assignment.type.incompatible)
        Flat<@Nullable String>.Inner l4 = nn;
    }

    void bounds() {
        // :: error: (type.argument.type.incompatible)
        Bounded<String>.Sub<@Nullable String>.Inner l1;
        // :: error: (type.argument.type.incompatible)
        Bounded<@Nullable String>.Sub<String>.Inner l2;
        Bounded<String>.Sub<String>.Inner l3;
    }

    // :: error: (type.argument.type.incompatible)
    Bounded<@Nullable String>.Sub<String>.Inner returnTypeBounds() {
        throw new Error();
    }

    void superIsInner(Top<String>.Base<@Nullable String>.Inner base) {
        Top<@Nullable String>.Sub<String>.Inner l1 =
                new Top<@Nullable String>().new Sub<String>().new Inner("", null);
        l1.t.toString();
        // :: error: (dereference.of.nullable)
        l1.a.toString();
        Top<String>.Sub<@Nullable String>.Inner l2 = base;
        // :: error: (dereference.of.nullable)
        l2.t.toString();
        l2.a.toString();
        // :: error: (assignment.type.incompatible)
        Top<String>.Sub<String>.Inner l3 = base;
        // :: error: (assignment.type.incompatible)
        Top<@Nullable String>.Sub<@Nullable String>.Inner l4 = base;
        // OtherTop<B> in Top<A> is a Top<B>.Base<A>.
        Top<@Nullable String>.OtherTop<String>.Inner l5 =
                new Top<@Nullable String>().new OtherTop<String>(new Top<String>())
                .new Inner(null, "");
        // :: error: (dereference.of.nullable)
        l5.t.toString();
        l5.a.toString();
    }

    void typeArguments(Top<String>.Base<@Nullable String>.Inner base) {
        List<Top<String>.Sub<@Nullable String>.Inner> l1 = new ArrayList<>();
        // :: error: (dereference.of.nullable)
        l1.get(0).t.toString();
        l1.add(base);
        List<Top<String>.Sub<String>.Inner> l2 = new ArrayList<>();
        // :: error: (argument.type.incompatible)
        l2.add(base);
    }
}
