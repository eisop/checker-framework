// @below-java17-jdk-skip-test

// A record component whose type names the member class Inner through a class that inherits it.
// The compiler generates the accessors without trees, so their types come from the components.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue2820Record {
    static class Super<T> {
        class Inner {
            T t;

            Inner(T t) {
                this.t = t;
            }
        }
    }

    static class Outer<X> {
        class Sub<B> extends Super<B> {}
    }

    record R(
            Outer<String>.Sub<@Nullable String>.Inner f,
            Outer<@Nullable String>.Sub<String>.Inner g) {
        void use(Super<String>.Inner nn, Super<@Nullable String>.Inner nble) {
            // :: error: (dereference.of.nullable)
            f().t.toString();
            g().t.toString();
            // :: error: (dereference.of.nullable)
            f.t.toString();
            g.t.toString();
            new R(nble, nn);
            // :: error: (argument.type.incompatible)
            new R(nn, nn);
            // :: error: (argument.type.incompatible)
            new R(nble, nble);
        }
    }

    record Compact(
            Outer<String>.Sub<@Nullable String>.Inner f,
            Outer<@Nullable String>.Sub<String>.Inner g) {
        Compact {
            // :: error: (dereference.of.nullable)
            f.t.toString();
            g.t.toString();
        }
    }

    void use(R r, Compact c) {
        // :: error: (dereference.of.nullable)
        r.f().t.toString();
        r.g().t.toString();
        // :: error: (dereference.of.nullable)
        c.f().t.toString();
        c.g().t.toString();
    }

    // An annotation before the type of a record component.
    record NullableList(@Nullable List<Outer<String>.Sub<String>.Inner> xs) {
        void use() {
            // :: error: (dereference.of.nullable)
            xs().size();
            // :: error: (dereference.of.nullable)
            xs.size();
        }
    }

    void useNullableList(List<Outer<String>.Sub<String>.Inner> nn) {
        new NullableList(nn);
        // :: error: (dereference.of.nullable)
        new NullableList(null).xs().size();
    }
}
