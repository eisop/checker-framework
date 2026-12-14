// A generic member class named through a simple-name qualifier, as Inner.Deep<Integer> or
// GSub.Inner<Integer>, has the enclosing type that javac computes, as Outer<String>.Inner or
// G<String>, not the raw Outer or G.

public class EisopIssue2746 {
    static class Outer<V> {
        V field;

        Outer(V v) {
            field = v;
        }

        class Inner {
            class Deep<W> {
                V dv = field;
            }

            class Plain {
                V pv = field;
            }
        }
    }

    static class Sub extends Outer<String> {
        Sub() {
            super("");
        }

        int simpleName(Inner.Deep<Integer> d) {
            return d.dv.length();
        }

        int qualifiedBySubclass(Sub.Inner.Deep<Integer> d) {
            return d.dv.length();
        }

        int qualifiedBySuperclass(Outer<String>.Inner.Deep<Integer> d) {
            return d.dv.length();
        }

        int notGeneric(Inner.Plain p) {
            return p.pv.length();
        }

        int creation(Inner i) {
            return i.new Deep<Integer>().dv.length();
        }
    }

    // A generic inner class named through a subclass of its declaring class.
    static class G<V> {
        V field;

        G(V v) {
            field = v;
        }

        class Inner<T> {
            V dv = field;

            class P {
                V pv = field;
            }
        }
    }

    static class GSub extends G<String> {
        GSub() {
            super("");
        }

        int qualifiedBySubclass(GSub.Inner<Integer> d) {
            return d.dv.length();
        }

        int memberOfQualifiedBySubclass(GSub.Inner<Integer>.P p) {
            return p.pv.length();
        }

        int simpleName(Inner<Integer> d) {
            return d.dv.length();
        }
    }

    static class Other {
        int fromOtherClass(GSub.Inner<Integer> d) {
            return d.dv.length();
        }
    }

    // A simple name in the header of a class that is a subclass of the declaring class.
    interface Marker<Q> {}

    static class Header<V> {
        class Inner {}

        class Nested extends Header<V> implements Marker<Inner> {}
    }

    static class HeaderSub extends Header<String> {
        class Nested2 extends Header<String> implements Marker<Inner> {}

        class Nested3 extends HeaderBase<Inner> {}
    }

    static class HeaderBase<Q> extends Header<String> {}

    // An inherited member class named through the subclass in its own header, whose supertypes
    // are needed to view the subclass as the declaring class.
    static class RecursiveMemberHeader extends RecursiveMemberBase<RecursiveMemberHeader.Inner> {}

    static class RecursiveMemberBase<T> {
        class Inner {}
    }

    static class QualifiedImplements extends QualifiedBase<String>
            implements Marker<QualifiedImplements.Inner> {}

    static class QualifiedBase<T> {
        class Inner {}
    }

    // A member class selected from a raw generic subclass is raw.
    static class RawBase<V> {
        class Inner {}
    }

    static class RawSub<X> extends RawBase<String> {
        <Z extends RawSub.Inner> void method(Z z) {}

        class N<Y extends RawSub.Inner> {}
    }

    static class RawUse {
        <Z extends RawSub.Inner> void method(Z z) {}

        void parameter(RawSub.Inner inner) {}
    }

    // Several names of a member class through the subclass in one type argument of its header.
    interface Two<A, B> {}

    static class ManyQualified
            extends RecursiveMemberBase<
                    Two<
                            ManyQualified.Inner,
                            Two<
                                    ManyQualified.Inner,
                                    Two<
                                            ManyQualified.Inner,
                                            Two<
                                                    ManyQualified.Inner,
                                                    Two<
                                                            ManyQualified.Inner,
                                                            ManyQualified.Inner>>>>>> {}
}
