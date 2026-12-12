// With EisopIssue2746Use.java: the types of members declared in another compilation unit with the
// simple name of an inherited member class have the annotated superclass as enclosing type.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2746Lib extends EisopIssue2746LibOuter<@Nullable String> {
    public EisopIssue2746Lib() {
        super(null);
    }

    public Inner field = new Inner();

    public void param(Inner p) {
        p.set(null);
    }

    public Inner ret() {
        return new Inner();
    }
}

class EisopIssue2746LibOuter<V extends @Nullable Object> {
    public V v;

    public EisopIssue2746LibOuter(V v) {
        this.v = v;
    }

    public class Inner {
        public void set(V x) {
            v = x;
        }

        public V get() {
            return v;
        }
    }
}
