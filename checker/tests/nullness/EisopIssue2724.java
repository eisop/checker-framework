// The explicit type arguments of a method or constructor invocation or of a method reference are
// validated like other written types.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2724 {
    static class Box<T extends @NonNull Object> {}

    <M> EisopIssue2724() {}

    static <M> void call() {}

    <U> void gm() {}

    void test() {
        // :: error: (type.argument.type.incompatible)
        Box<@Nullable String> local;
        // :: error: (type.argument.type.incompatible)
        EisopIssue2724.<Box<@Nullable String>>call();
        // :: error: (type.argument.type.incompatible)
        new <Box<@Nullable String>>EisopIssue2724();
        // :: error: (type.argument.type.incompatible)
        Runnable run = EisopIssue2724::<Box<@Nullable String>>call;
        // :: error: (type.argument.type.incompatible)
        this.<List<Box<@Nullable String>>>gm();
        // :: error: (type.argument.type.incompatible)
        this.<Box<@Nullable String>[]>gm();
        this.<Box<String>>gm();
        this.<@Nullable String>gm();
    }

    interface Task<A extends Object> {
        void run();

        default int hash(A item) {
            return item.hashCode();
        }
    }

    static <M extends Object> M same(M value) {
        return value;
    }

    static void unsound() {
        // :: error: (type.argument.type.incompatible)
        EisopIssue2724.<Task<@Nullable String>>same(() -> {}).hash(null);
    }

    static <U extends @NonNull Object> int hash(U u) {
        return u.hashCode();
    }

    static class Gen<G> {
        <M> Gen() {}

        int size() {
            return 0;
        }
    }

    void methodReferences() {
        // The explicit type argument of a method reference is within the bound of the type
        // parameter of the method.
        // :: error: (type.argument.type.incompatible)
        Function<@Nullable String, Integer> f = EisopIssue2724::<@Nullable String>hash;
        Function<String, Integer> ok = EisopIssue2724::<String>hash;
        // The type before :: is validated, as is the declared type.
        // :: error: (type.argument.type.incompatible) :: error: (type.argument.type.incompatible)
        Function<Gen<Box<@Nullable String>>, Integer> g = Gen<Box<@Nullable String>>::size;
        Supplier<Gen<String>> s = Gen<String>::new;
    }

    void constructors() {
        // Both the constructor's and the class's type argument are reported.
        // :: error: (type.argument.type.incompatible) :: error: (type.argument.type.incompatible)
        Object o = new <Box<@Nullable String>>Gen<Box<@Nullable String>>();
        // :: error: (type.argument.type.incompatible)
        Object anon = new <Box<@Nullable String>>Gen<String>() {};
        Object raw = this.<Box>gmRaw();
        Object unbounded = this.<Box<?>>gmRaw();
    }

    <U> @Nullable U gmRaw() {
        return null;
    }

    static class Sub extends EisopIssue2724 {
        Sub() {
            // :: error: (type.argument.type.incompatible)
            <Box<@Nullable String>>super();
        }

        void callSuper() {
            // :: error: (type.argument.type.incompatible)
            super.<Box<@Nullable String>>gm();
        }
    }

    // For a raw type before ::, the type arguments of the class come from the function type.
    static class Raw<T extends @Nullable Object> {
        <U extends T> int bounded() {
            return 0;
        }
    }

    Function<Raw<@Nullable String>, Integer> rawQualifier = Raw::<@Nullable String>bounded;
    Function<Raw<@Nullable String>, Integer> written =
            Raw<@Nullable String>::<@Nullable String>bounded;
}
