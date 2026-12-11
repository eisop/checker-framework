// @below-java17-jdk-skip-test

public class EisopIssue2820Binding {
    static class Super<T> {
        class Inner {}
    }

    static class Outer<X> {
        class Sub<B> extends Super<B> {}
    }

    void bindingVariable(Object o) {
        if (o instanceof Outer<?>.Sub<?>.Inner i) {}
    }
}
