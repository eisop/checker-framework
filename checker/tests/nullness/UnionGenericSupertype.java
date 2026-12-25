// @below-java10-jdk-skip-test

// Tests that a value whose class is not a subclass of an alternative of a union type is compared
// with the least upper bound of the alternatives, including the qualifiers on the type arguments of
// its supertypes.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

class UnionGenericSupertype {
    interface Source<T extends @Nullable Object> {
        T get();
    }

    interface Sink<T extends @Nullable Object> {
        void put(T t);
    }

    interface SubSource<U extends @Nullable Object> extends Source<U> {}

    static class A extends RuntimeException implements Source<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class B extends RuntimeException implements Source<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class Compatible extends RuntimeException implements Source<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class Incompatible extends RuntimeException implements Source<@Nullable String> {
        @Override
        public @Nullable String get() {
            return null;
        }
    }

    static class Sub1 extends RuntimeException implements SubSource<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class Sub2 extends RuntimeException implements SubSource<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class SubIncompatible extends RuntimeException implements SubSource<@Nullable String> {
        @Override
        public @Nullable String get() {
            return null;
        }
    }

    static class InheritsCompatible extends Compatible {}

    static class InheritsIncompatible extends Incompatible {}

    static class Both1 extends RuntimeException implements Source<String>, Sink<String> {
        @Override
        public String get() {
            return "";
        }

        @Override
        public void put(String s) {}
    }

    static class Both2 extends RuntimeException implements Source<String>, Sink<String> {
        @Override
        public String get() {
            return "";
        }

        @Override
        public void put(String s) {}
    }

    static class BothCompatible extends RuntimeException implements Source<String>, Sink<String> {
        @Override
        public String get() {
            return "";
        }

        @Override
        public void put(String s) {}
    }

    static class SinkIncompatible extends RuntimeException
            implements Source<String>, Sink<@Nullable String> {
        @Override
        public String get() {
            return "";
        }

        @Override
        public void put(@Nullable String s) {}
    }

    static class Nested1 extends RuntimeException implements Source<List<String>> {
        @Override
        public List<String> get() {
            return new ArrayList<>();
        }
    }

    static class Nested2 extends RuntimeException implements Source<List<String>> {
        @Override
        public List<String> get() {
            return new ArrayList<>();
        }
    }

    static class NestedCompatible extends RuntimeException implements Source<List<String>> {
        @Override
        public List<String> get() {
            return new ArrayList<>();
        }
    }

    static class NestedIncompatible extends RuntimeException
            implements Source<List<@Nullable String>> {
        @Override
        public List<@Nullable String> get() {
            return new ArrayList<>();
        }
    }

    static class Self1 extends RuntimeException implements Comparable<Self1> {
        @Override
        public int compareTo(Self1 other) {
            return 0;
        }
    }

    static class Self2 extends RuntimeException implements Comparable<Self2> {
        @Override
        public int compareTo(Self2 other) {
            return 0;
        }
    }

    static class Self3 extends RuntimeException implements Comparable<Self3> {
        @Override
        public int compareTo(Self3 other) {
            return 0;
        }
    }

    static class Plain1 extends RuntimeException {}

    static class Plain2 extends RuntimeException {}

    static <T> List<T> list(T t) {
        return new ArrayList<>();
    }

    public static void main(String[] args) {
        try {
            throw new A();
        } catch (A | B e) {
            var l = list(e);
            // :: error: (argument.type.incompatible)
            l.add(new Incompatible());
            l.get(0).get().length();
        }
    }

    <
                    X extends RuntimeException & Source<String>,
                    Y extends RuntimeException & Source<@Nullable String>,
                    Z extends Y>
            void genericInterface(X x, Y y, Z z, @Nullable Compatible n, boolean b) {
        try {
            genericInterface(x, y, z, n, b);
        } catch (A | B e) {
            var l = list(e);
            l.add(e);
            l.add(new A());
            l.add(new Compatible());
            l.add(new InheritsCompatible());
            l.add(new Sub1());
            l.add(x);
            l.add(b ? new Compatible() : new Sub1());
            l.addAll(list(new Compatible()));
            // :: error: (argument.type.incompatible)
            l.add(n);
            // :: error: (argument.type.incompatible)
            l.add(new InheritsIncompatible());
            // :: error: (argument.type.incompatible)
            l.add(new SubIncompatible());
            // An intersection type.
            // :: error: (argument.type.incompatible)
            l.add(y);
            // :: error: (argument.type.incompatible)
            l.add(z);
            // :: error: (argument.type.incompatible)
            l.add(b ? new Compatible() : new Incompatible());
            // :: error: (argument.type.incompatible)
            l.add(b ? new Incompatible() : new SubIncompatible());
            // :: error: (argument.type.incompatible) :: error: (type.arguments.not.inferred)
            l.addAll(list(new Incompatible()));
            try {
                l.clear();
            } catch (B | Compatible f) {
                l.add(f);
            } catch (A | Incompatible f) {
                // :: error: (argument.type.incompatible)
                l.add(f);
            }
        }
    }

    void inheritedInterface() {
        try {
            inheritedInterface();
        } catch (Sub1 | Sub2 e) {
            // :: error: (argument.type.incompatible)
            list(e).add(new SubIncompatible());
        }
        try {
            inheritedInterface();
        } catch (Sub1 | A | B e) {
            var l = list(e);
            l.add(new Sub2());
            l.add(new Compatible());
            // :: error: (argument.type.incompatible)
            l.add(new SubIncompatible());
        }
    }

    void severalInterfaces() {
        try {
            severalInterfaces();
        } catch (Both1 | Both2 e) {
            var l = list(e);
            l.add(new BothCompatible());
            // :: error: (argument.type.incompatible)
            l.add(new SinkIncompatible());
        }
    }

    void nestedTypeArgument() {
        try {
            nestedTypeArgument();
        } catch (Nested1 | Nested2 e) {
            var l = list(e);
            l.add(new NestedCompatible());
            // :: error: (argument.type.incompatible)
            l.add(new NestedIncompatible());
        }
    }

    void recursiveBound() {
        try {
            recursiveBound();
        } catch (Self1 | Self2 e) {
            list(e).add(new Self3());
        }
    }

    void noTypeArguments(RuntimeException r, @Nullable RuntimeException n) {
        try {
            noTypeArguments(r, n);
        } catch (Plain1 | Plain2 e) {
            var l = list(e);
            l.add(r);
            l.add(new Incompatible());
            // :: error: (argument.type.incompatible)
            l.add(n);
        }
    }
}
