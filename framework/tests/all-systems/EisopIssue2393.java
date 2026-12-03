// An unchecked invocation whose return type is an array of a generic type. The erasure of the
// return type, such as I[] for I<T>[], is compatible with the parameterized target type by
// unchecked conversion.

import java.util.List;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2393 {
    interface I<A> {}

    static <T> I<T>[] find(List<I<T>> c) {
        throw new Error();
    }

    static <T> I<T>[][] find2(List<I<T>> c) {
        throw new Error();
    }

    static <T> List<T>[] identity(List<T>[] p) {
        return p;
    }

    static <T> List<T>[][] identity2(List<T>[][] p) {
        return p;
    }

    static <T extends Comparable<T>> T[] bounded(List<T> p) {
        throw new Error();
    }

    static <T extends Object & Comparable<T>> T[] intersection(List<T> p) {
        throw new Error();
    }

    static <T> void take(I<T>[] p) {}

    void rawArgument(List c) {
        I<String>[] r1 = find(c);
        I<String>[][] r2 = find2(c);
        I[] r3 = find(c);
        Object r4 = find2(c);
        I<String>[] r5 = find(c).clone();
        take(find(c));
    }

    void rawArrayArgument(List[] ca, List[][] caa, I[] ia) {
        List<String>[] r1 = identity(ca);
        List<String>[][] r2 = identity2(caa);
        List[] r3 = identity(ca);
        take(ia);
    }

    void erasedBound(List c) {
        Comparable[] r1 = bounded(c);
        Comparable<String>[] r2 = bounded(c);
        Object[] r3 = intersection(c);
    }
}
