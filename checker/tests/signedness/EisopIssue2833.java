// @below-java14-jdk-skip-test

// A conditional or switch expression passed where a capture of a wildcard with a lower bound is
// expected is checked by its result expressions, which are Strings or Integers here, not by their
// least upper bound, the captured type variable.

import org.checkerframework.checker.signedness.qual.Unsigned;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2833 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }

        void set(B b) {
            this.b = b;
        }

        void fill(Supplier<B> s) {}

        @Unsigned B unsigned() {
            throw new Error();
        }
    }

    static <T> T id(T t) {
        return t;
    }

    static <B> Function<Function<Cell<B>, B>, Cell<B>> store(Cell<B> c) {
        throw new Error();
    }

    static boolean flag;

    static void conditional(
            List<? super Integer> li,
            List<? super String> ls,
            Cell<? super Integer> c,
            Cell<? super String> cs,
            int i,
            String s) {
        li.add(flag ? id(1) : id(2));
        li.add(flag ? id(i) : id(i));
        ls.add(flag ? id("a") : id("b"));
        ls.add(flag ? id(s) : id(s));
        c.set(flag ? id(1) : id(2));
        cs.set(flag ? id("a") : id(s));
        cs.b = flag ? id("a") : id(s);
        ls.add(flag ? "a" : id("b"));
        ls.add(flag ? "a" : "b");
        ls.add(flag ? s : id(s));
        ls.add(
                switch (i) {
                    case 1 -> id("a");
                    default -> id(s);
                });
    }

    static void lambda(Cell<? super String> c, Cell<? super Integer> ci, String s, Integer boxed) {
        store(c).apply(x -> flag ? "a" : "b");
        store(c).apply(x -> flag ? s : s);
        store(c).apply(x -> {
            return flag ? s : "b";
        });
        store(ci).apply(x -> flag ? 1 : 2);
        c.fill(() -> flag ? s : "b");
        ci.fill(() -> flag ? boxed : 1);
    }

    // An explicitly qualified value of a capture of `? super String` is not a String: the capture
    // may be `@Signed Object`. So its qualifier is checked even though the lower bound is a String.
    static void qualifiedCapture(Cell<? super String> c) {
        // :: error: (return.type.incompatible)
        store(c).apply(x -> x.unsigned());
    }
}
