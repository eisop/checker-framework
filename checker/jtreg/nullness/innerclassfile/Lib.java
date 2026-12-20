import org.checkerframework.checker.nullness.qual.Nullable;

class Outer<V extends @Nullable Object> {
    V f;

    Outer(V v) {
        f = v;
    }

    class Inner {
        V get() {
            return f;
        }
    }
}

class Sub extends Outer<@Nullable String> {
    Sub() {
        super(null);
    }

    class C extends Inner {}

    static class SN extends Inner {
        SN(Sub s) {
            s.super();
        }
    }
}
