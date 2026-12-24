// A member class of a raw type has an erased superclass, so an inner class of that superclass is a
// member of a raw type, too.

import org.checkerframework.checker.tainting.qual.Untainted;

@SuppressWarnings({"unchecked", "rawtypes"})
class EisopIssue3100 {
    static class Outer<T> {
        T f;

        Outer(T f) {
            this.f = f;
        }

        class Inner {
            T get() {
                return f;
            }
        }
    }

    static class A<X> {
        class Sub extends Outer<@Untainted String> {
            Sub(@Untainted String s) {
                super(s);
            }
        }
    }

    <T extends A.Sub> @Untainted Object raw(T t) {
        // :: error: (return.type.incompatible)
        return t.new Inner().get();
    }

    <T extends A<String>.Sub> @Untainted Object parameterized(T t) {
        return t.new Inner().get();
    }
}
