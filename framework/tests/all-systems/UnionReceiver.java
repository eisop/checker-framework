// Tests type argument inference for an argument of a method whose receiver has a union type, the
// type of a multi-catch parameter, or an intersection type.

import java.io.Serializable;

class UnionReceiver {
    interface Consumer<X> {
        void consume(X x);
    }

    static class E1 extends RuntimeException implements Consumer<String> {
        @Override
        public void consume(String s) {}
    }

    static class E2 extends RuntimeException implements Consumer<String> {
        @Override
        public void consume(String s) {}
    }

    static class A implements Consumer<String>, Serializable {
        @Override
        public void consume(String s) {}
    }

    static class B implements Consumer<String>, Serializable {
        @Override
        public void consume(String s) {}
    }

    static <T> T id(T t) {
        return t;
    }

    void union(String s) {
        try {
            union(s);
        } catch (E1 | E2 e) {
            e.addSuppressed(id(e));
            e.consume(id(s));
        }
    }

    void intersection(boolean b, A x, B y, String s) {
        (b ? x : y).consume(id(s));
    }
}
