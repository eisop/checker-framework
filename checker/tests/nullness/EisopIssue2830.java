// A method reference to a method of an array type is checked as the equivalent lambda is: the
// method is invoked on the first parameter of the function type, whose qualifiers are not those
// of the array type before `::`. Each method reference is next to its lambda, which is rejected in
// the same cases, though with other message keys.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2830<T> {
    static <X, R> R app(X x, Function<X, R> f) {
        return f.apply(x);
    }

    static <X, R> R make(Function<X, R> f) {
        throw new Error();
    }

    void inferred(@Nullable String[] elts, @Nullable T[] ts, @Nullable String[][] nested) {
        @Nullable String[] e = app(elts, String[]::clone);
        @Nullable String[] e2 = app(elts, a -> a.clone());
        @Nullable T[] t = app(ts, T[]::clone);
        @Nullable T[] t2 = app(ts, a -> a.clone());
        @Nullable String[][] n = app(nested, String[][]::clone);
        @Nullable String[][] n2 = app(nested, a -> a.clone());
        int h = app(elts, String[]::hashCode);
        int h2 = app(elts, a -> a.hashCode());
        // Nothing but the method reference determines the type arguments.
        String[] s = make(String[]::clone);
        Object[] o = make(String[]::clone);
    }

    void inferredSubtype(@Nullable Integer[] ints) {
        // The clone is a Number[]; its elements are those of the Integer[].
        @Nullable Number[] n = app(ints, Number[]::clone);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        Number[] n2 = app(ints, Number[]::clone);
    }

    void nullableArray() {
        // :: error: (methodref.receiver.invalid) :: error: (methodref.return.invalid)
        Function<String @Nullable [], Object> clone = String[]::clone;
        // :: error: (dereference.of.nullable) :: error: (return.type.incompatible)
        Function<String @Nullable [], Object> clone2 = a -> a.clone();
        // :: error: (methodref.receiver.invalid)
        Function<String @Nullable [], String> toString = String[]::toString;
        // :: error: (dereference.of.nullable)
        Function<String @Nullable [], String> toString2 = a -> a.toString();
        // :: error: (methodref.receiver.invalid)
        Function<String @Nullable [], Integer> hashCode = String[]::hashCode;
        // :: error: (dereference.of.nullable)
        Function<String @Nullable [], Integer> hashCode2 = a -> a.hashCode();
        // :: error: (methodref.receiver.invalid)
        Function<String @Nullable [], Class<?>> getClass = String[]::getClass;
        // :: error: (dereference.of.nullable)
        Function<String @Nullable [], Class<?>> getClass2 = a -> a.getClass();
        // :: error: (methodref.receiver.invalid)
        BiFunction<String @Nullable [], Object, Boolean> equals = String[]::equals;
        // :: error: (dereference.of.nullable)
        BiFunction<String @Nullable [], Object, Boolean> equals2 = (a, b) -> a.equals(b);
        // :: error: (methodref.receiver.invalid) :: error: (methodref.return.invalid)
        Function<int @Nullable [], int[]> primitive = int[]::clone;
        // :: error: (dereference.of.nullable) :: error: (return.type.incompatible)
        Function<int @Nullable [], int[]> primitive2 = a -> a.clone();
        // :: error: (methodref.receiver.invalid) :: error: (methodref.return.invalid)
        Function<T @Nullable [], T[]> typeVariable = T[]::clone;
        // :: error: (dereference.of.nullable) :: error: (return.type.incompatible)
        Function<T @Nullable [], T[]> typeVariable2 = a -> a.clone();

        Function<String[], Object> ok = String[]::clone;
        Function<String[], String> ok2 = String[]::toString;
        BiFunction<String[], @Nullable Object, Boolean> ok3 = String[]::equals;
        Function<int[], int[]> ok4 = int[]::clone;
    }

    void nullableElements() {
        // :: error: (methodref.return.invalid)
        Function<@Nullable String[], String[]> clone = String[]::clone;
        // :: error: (return.type.incompatible)
        Function<@Nullable String[], String[]> clone2 = a -> a.clone();
        // :: error: (methodref.return.invalid)
        Function<@Nullable T[], T[]> typeVariable = T[]::clone;
        // :: error: (return.type.incompatible)
        Function<@Nullable T[], T[]> typeVariable2 = a -> a.clone();
        // The outer array is non-null and its elements, which are arrays, are nullable.
        // :: error: (methodref.return.invalid)
        Function<String[] @Nullable [], String[][]> nested = String[][]::clone;
        // :: error: (return.type.incompatible)
        Function<String[] @Nullable [], String[][]> nested2 = a -> a.clone();

        Function<@Nullable String[], @Nullable String[]> ok = String[]::clone;
        Function<String[], @Nullable String[]> ok2 = String[]::clone;
        Function<@Nullable T[], @Nullable T[]> ok3 = T[]::clone;
        Function<String[] @Nullable [], String[] @Nullable []> ok4 = String[][]::clone;
        Function<@Nullable String[], String> ok5 = String[]::toString;
    }

    void bound(@Nullable String[] elts, String @Nullable [] strings) {
        // :: error: (methodref.return.invalid)
        Supplier<String[]> clone = elts::clone;
        // :: error: (return.type.incompatible)
        Supplier<String[]> clone2 = () -> elts.clone();
        // :: error: (methodref.receiver.bound.invalid) :: error: (methodref.return.invalid)
        Supplier<String[]> nullable = strings::clone;
        // :: error: (dereference.of.nullable) :: error: (return.type.incompatible)
        Supplier<String[]> nullable2 = () -> strings.clone();
        // :: error: (methodref.receiver.bound.invalid)
        Supplier<String> toString = strings::toString;
        // :: error: (dereference.of.nullable)
        Supplier<String> toString2 = () -> strings.toString();

        Supplier<@Nullable String[]> ok = elts::clone;
    }

    void writtenQualifier() {
        // The qualifier of the array type before `::` is not that of the array that clone is
        // invoked on.
        // :: error: (methodref.receiver.invalid) :: error: (methodref.return.invalid)
        Function<String @Nullable [], Object> clone = String @Nullable []::clone;
    }
}
