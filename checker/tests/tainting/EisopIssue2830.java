// The clone of an array has the qualifiers of the array that clone is invoked on, also for a
// method reference such as `String[]::clone`: they are those of the first parameter of the
// function type, not those of the array type before `::`. Each method reference is next to its
// lambda.

import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2830 {
    static <X, R> R app(X x, Function<X, R> f) {
        return f.apply(x);
    }

    void inferred(
            @Untainted String[] elts,
            String @Untainted [] array,
            @Untainted String @Untainted [] both,
            String[] tainted) {
        @Untainted String[] e = app(elts, String[]::clone);
        @Untainted String[] e2 = app(elts, a -> a.clone());
        String @Untainted [] a = app(array, String[]::clone);
        String @Untainted [] a2 = app(array, x -> x.clone());
        @Untainted String @Untainted [] b = app(both, String[]::clone);
        @Untainted String @Untainted [] b2 = app(both, x -> x.clone());
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        @Untainted String[] t = app(tainted, String[]::clone);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        @Untainted String[] t2 = app(tainted, x -> x.clone());
    }

    void functionType(@Untainted String[] elts, String[] tainted) {
        // :: error: (methodref.return.invalid)
        Function<String[], @Untainted String[]> elements = String[]::clone;
        // :: error: (return.type.incompatible)
        Function<String[], @Untainted String[]> elements2 = a -> a.clone();
        // :: error: (methodref.return.invalid)
        Function<String[], String @Untainted []> array = String[]::clone;
        // :: error: (return.type.incompatible)
        Function<String[], String @Untainted []> array2 = a -> a.clone();
        // :: error: (methodref.return.invalid)
        Function<int[], int @Untainted []> primitive = int[]::clone;
        // :: error: (return.type.incompatible)
        Function<int[], int @Untainted []> primitive2 = a -> a.clone();
        // :: error: (methodref.return.invalid)
        Function<String[][], @Untainted String[][]> nested = String[][]::clone;
        // :: error: (return.type.incompatible)
        Function<String[][], @Untainted String[][]> nested2 = a -> a.clone();
        // :: error: (methodref.return.invalid)
        Supplier<@Untainted String[]> bound = tainted::clone;
        // :: error: (return.type.incompatible)
        Supplier<@Untainted String[]> bound2 = () -> tainted.clone();

        Function<@Untainted String[], @Untainted String[]> ok = String[]::clone;
        Function<String @Untainted [], String @Untainted []> ok2 = String[]::clone;
        Function<int @Untainted [], int @Untainted []> ok3 = int[]::clone;
        Function<@Untainted String[][], @Untainted String[][]> ok4 = String[][]::clone;
        Supplier<@Untainted String[]> ok5 = elts::clone;
        Function<String[], Class<?>> ok6 = String[]::getClass;
        Function<String[], String> ok7 = String[]::toString;
    }
}
