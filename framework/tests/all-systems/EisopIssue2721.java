// An unchecked invocation whose return type mentions a type parameter of the method. javac infers
// the type arguments without the target type and then checks the erasure of the instantiated
// return type against the target type. That type can be compatible with the target type when the
// erasure of the declared return type is not: the erasure of T[] is Object[] if the first bound
// of T is Object, but T is instantiated to a subtype of Comparable below.

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2721 {
    static <T extends Object & Comparable<T>> T[] intersectionArray(List<T> c) {
        throw new Error();
    }

    static <T extends Object & Comparable<T>> T intersection(List<T> c) {
        throw new Error();
    }

    static <T extends Object & Comparable<T>> List<T> intersectionList(List<T> c) {
        throw new Error();
    }

    static <T extends Number & Comparable<T>> T[] classIntersectionArray(List<T> c) {
        throw new Error();
    }

    static <T extends Number & Comparable<T>> T classIntersection(List<T> c) {
        throw new Error();
    }

    static <T extends Number> T[] classBoundArray(List<T> c) {
        throw new Error();
    }

    static <T extends Number> T classBound(List<T> c) {
        throw new Error();
    }

    static <T extends List<T>> T recursiveBound(List<T> c) {
        throw new Error();
    }

    static <T> T second(List<T> c, T t) {
        return t;
    }

    static <T> T[] secondArray(List<T> c, T t) {
        throw new Error();
    }

    static <T> List<T> secondList(List<T> c, T t) {
        throw new Error();
    }

    static <T> List<T> list(List<T> c) {
        throw new Error();
    }

    static <T> T id(T t) {
        return t;
    }

    static <T> void take(T[] p) {}

    static <T> void takeList(List<T> p) {}

    static <T extends Comparable<T>> void takeComparable(T p) {}

    static <T extends Comparable<T>> void takeComparableArray(T[] p) {}

    void assignment(List c, ArrayList<Integer> ai) {
        Comparable<String>[] r1 = intersectionArray(c);
        Comparable<String> r2 = intersection(c);
        List<String> r3 = intersectionList(c);
        Number[] r4 = classIntersectionArray(c);
        Number r5 = classIntersection(c);
        Number[] r6 = classBoundArray(c);
        Number r7 = classBound(c);
        List<String> r8 = recursiveBound(c);
        String r9 = second(c, "x");
        String[] r10 = secondArray(c, "x");
        List<String> r11 = secondList(c, 1);
        List<String> r12 = second(c, ai);
        List<String> r13 = list(c);
    }

    void argument(List c, ArrayList<Integer> ai) {
        Comparable<String>[] r1 = id(intersectionArray(c));
        Comparable<Integer> r2 = id(intersection(c));
        List<String> r3 = id(second(c, ai));
        String[] r4 = id(secondArray(c, "x"));
        take(intersectionArray(c));
        take(secondArray(c, "x"));
        takeList(second(c, ai));
        takeList(intersectionList(c));
        takeComparable(intersection(c));
        takeComparableArray(intersectionArray(c));
    }

    Comparable<String>[] returnArray(List c) {
        return intersectionArray(c);
    }

    Comparable<String> returnTypeVariable(List c) {
        return intersection(c);
    }

    List<String> returnList(List c) {
        return intersectionList(c);
    }

    String[] returnSecondArray(List c) {
        return secondArray(c, "x");
    }

    Comparable<String>[] conditional(List c, boolean b) {
        return b ? intersectionArray(c) : intersectionArray(c);
    }
}
