// A capture of a generic method invocation with an F-bounded type parameter, as an argument of
// another generic method.

import java.util.List;
import java.util.function.Function;

public class EisopIssue2742 {
    interface Coll<T, A, R> {
        T t();

        A a();

        R r();
    }

    static <T extends Comparable<T>> Coll<T, ?, List<T>> fb() {
        throw new Error();
    }

    static <T extends Comparable<T>> Coll<T, ? extends List<T>, List<T>> fbExt() {
        throw new Error();
    }

    static <X> X id(X x) {
        return x;
    }

    static <U, A, R> R use4(Coll<? extends U, A, R> c, Function<U, ?> f) {
        throw new Error();
    }

    static <U, A, R, C extends Coll<? extends U, A, R>> C use5(C c, Function<U, ?> f) {
        throw new Error();
    }

    String m() {
        return use4(fb(), x -> x.toString()).get(0).toString();
    }

    Object ext1() {
        return id(fbExt());
    }

    Object ext2() {
        Object o = fbExt();
        // :: error: (argument.type.incompatible)
        return id(fbExt()).a().get(0).compareTo(null);
    }

    String ext3() {
        return use4(fbExt(), x -> x.toString()).get(0).toString();
    }

    void whole() {
        use5(fb(), x -> x.toString()).r().get(0).toString();
        use5(fb(), x -> x.toString()).t().toString();
    }

    static <X> void sup(Coll<? super X, ?, ?> c) {}

    void superBound() {
        sup(fb());
    }
}
