// With EisopIssue2746HeaderClient.java: a simple name of an inherited member class in the header of
// a
// class in another compilation unit has the annotated superclass as enclosing type.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;

public class EisopIssue2746HeaderLib extends EisopIssue2746HeaderLibOuter<@Nullable String> {
    public EisopIssue2746HeaderLib() {
        super(null);
    }

    public class N implements EisopIssue2746HeaderLibSource<Inner> {
        @Override
        public Inner produce() {
            return new Inner();
        }
    }

    public class L extends ArrayList<Inner> {}
}

class EisopIssue2746HeaderLibOuter<V extends @Nullable Object> {
    V v;

    EisopIssue2746HeaderLibOuter(V v) {
        this.v = v;
    }

    public class Inner {
        public V get() {
            return v;
        }
    }
}

interface EisopIssue2746HeaderLibSource<T> {
    T produce();
}
