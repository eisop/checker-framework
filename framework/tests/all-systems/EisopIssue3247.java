// Test case for https://github.com/eisop/checker-framework/issues/3247 :
// a parameter of a method that is inherited from a raw type has a wildcard whose bound is the type
// argument of the raw type.

public class EisopIssue3247 {
    static class Foo<T> {
        void extendsBound(Foo<? extends T> x) {}

        void superBound(Foo<? super T> x) {}

        void nested(Foo<Foo<? extends T>> x) {}

        Foo<Foo<? extends T>> extendsResult() {
            throw new AssertionError();
        }

        Foo<Foo<? super T>> superResult() {
            throw new AssertionError();
        }
    }

    static class Bar<T> extends Foo<T> {}

    @SuppressWarnings("rawtypes")
    static class Baz extends Bar {
        @Override
        void extendsBound(Foo x) {}

        @Override
        void superBound(Foo x) {}

        @Override
        void nested(Foo x) {}

        @Override
        Foo<Foo<String>> extendsResult() {
            throw new AssertionError();
        }

        @Override
        Foo<Foo<String>> superResult() {
            throw new AssertionError();
        }
    }
}
