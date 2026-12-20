// The types below name the member class Inner through a class that inherits it. javac gives them
// the type of the class that declares Inner, as Super<String>.Inner, which, as Super is a static
// class, has no enclosing type itself; Top<A>.Base<T>.Inner is declared in an inner class instead.

import java.util.List;
import java.util.function.Consumer;

public class EisopIssue2820 {
    static class Super<T> {
        class Inner {}

        class GenericInner<U> {}
    }

    interface Iface<T> {
        class Nested {}

        class Impl<Q> implements Iface<Q> {}
    }

    static class Outer<X> {
        class Sub<B> extends Super<B> {}

        class Deep<C> {
            class DeepSub<D> extends Super<D> {}
        }

        class SubOfSub extends Sub<X> {}
    }

    static class Flat<B> extends Super<B> {}

    static class SuperSub<X> extends Super<X> {
        class Mid<Y> extends SuperSub<Y> {}
    }

    static class Top<A> {
        class Base<T> {
            class Inner {}
        }

        class Sub<B> extends Base<B> {}

        class OtherTop<B> extends Top<B>.Base<A> {
            OtherTop(Top<B> top) {
                top.super();
            }
        }
    }

    Outer<String>.Sub<String>.Inner field;
    Outer<String>.Sub<String>.Inner[] arrayField;

    EisopIssue2820(Outer<String>.Sub<String>.Inner param, Outer<String>.Sub<String>.Inner[] array) {
        this.field = param;
        this.arrayField = array;
    }

    void parameter(Outer<String>.Sub<String>.Inner i) {}

    Outer<String>.Sub<String>.Inner returnType() {
        throw new Error();
    }

    <Z extends Outer<String>.Sub<String>.Inner> void typeParameterBound(Z z) {}

    void typeArguments(
            List<Outer<String>.Sub<String>.Inner> l,
            List<? extends Outer<String>.Sub<String>.Inner> w) {
        for (Outer<String>.Sub<String>.Inner x : l) {}
    }

    void local(Super<String>.Inner s) {
        Outer<String>.Sub<String>.Inner l = s;
        Super<String>.Inner s2 = l;
    }

    void cast(Object o) {
        Object c = (Outer<?>.Sub<?>.Inner) o;
        boolean b = o instanceof Outer<?>.Sub<?>.Inner;
        Object a = new Outer<?>.Sub<?>.Inner[0];
    }

    Object creation(Outer<String>.Sub<String> s) {
        return s.new Inner();
    }

    void lambda() {
        Consumer<Outer<String>.Sub<String>.Inner> c = (Outer<String>.Sub<String>.Inner x) -> {};
    }

    class Extends extends Outer<String>.Sub<String>.Inner {
        Extends(Outer<String>.Sub<String> s) {
            s.super();
        }
    }

    void deeper(
            Outer<String>.Deep<Integer>.DeepSub<String>.Inner i,
            Outer<String>.SubOfSub.Inner j,
            SuperSub<String>.Mid<Integer>.Inner k,
            SuperSub<String>.Mid<Integer>.Mid<Integer>.Inner l) {}

    void innerDeclaringClass(
            Top<String>.Sub<Integer>.Inner i, Top<String>.OtherTop<Integer>.Inner j) {}

    void flat(Flat<String>.Inner i, Super<String>.Inner s) {
        Flat<String>.Inner l = s;
        Super<String>.Inner s2 = i;
    }

    void wildcards(Outer<? extends String>.Sub<? super String>.Inner i) {}

    void genericMember(
            Outer<String>.Sub<String>.GenericInner<Integer> i,
            Outer<String>.Sub<String>.GenericInner<Integer>[] j) {}

    void raw(Outer.Sub.Inner i, Outer.Sub.GenericInner j, Flat.Inner k) {}

    void staticMember(Iface.Impl.Nested i) {}
}
