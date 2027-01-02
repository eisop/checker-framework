// Test case for https://github.com/eisop/checker-framework/issues/3248 :
// the type of an argument is a type variable whose bound has a wildcard as type argument. The type
// variable of the invoked method is inferred to be the bound of that wildcard.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue3248 {
    interface Bar<T extends @Nullable Object> {
        Bar<T> self();
    }

    interface Baz<T> {
        T get();

        T overloaded(int i);

        T overloaded(String s);
    }

    static <T extends @Nullable Object> Bar<T> newBar() {
        throw new AssertionError();
    }

    static <U extends @Nullable Object> Bar<U> bar(Bar<? extends U> bar) {
        throw new AssertionError();
    }

    static <U extends @Nullable Object> Bar<U> supply(Supplier<? extends Bar<? extends U>> fn) {
        throw new AssertionError();
    }

    static <U extends @Nullable Object> Bar<U> apply(
            Function<Integer, ? extends Bar<? extends U>> fn) {
        throw new AssertionError();
    }

    <B extends Bar<? extends @Nullable String>> void nullable(
            B b, Baz<? extends Bar<? extends @Nullable String>> fn, boolean cond) {
        Bar<@Nullable String> ok1 = bar(b).self();
        Bar<@Nullable String> ok2 = supply(fn::get).self();
        Bar<@Nullable String> ok3 = supply(() -> cond ? (fn.get()) : newBar()).self();
        Bar<@Nullable String> ok4 = apply(fn::overloaded).self();

        // :: error: (assignment.type.incompatible)
        Bar<@NonNull String> bad1 = bar(b).self();
        // :: error: (assignment.type.incompatible)
        Bar<@NonNull String> bad2 = supply(fn::get).self();
        // :: error: (assignment.type.incompatible)
        Bar<@NonNull String> bad3 = supply(() -> cond ? (fn.get()) : newBar()).self();
        // :: error: (assignment.type.incompatible)
        Bar<@NonNull String> bad4 = apply(fn::overloaded).self();
    }

    <B extends Bar<? extends String>> void nonNull(B b, Baz<? extends Bar<? extends String>> fn) {
        Bar<String> ok1 = bar(b).self();
        Bar<String> ok2 = supply(fn::get).self();
        Bar<String> ok3 = supply(() -> fn.get()).self();
        Bar<String> ok4 = apply(fn::overloaded).self();
    }
}
