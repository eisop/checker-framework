// Test case for eisop#2294: an override in an inner class that extends its outer class with a
// type argument that refers to the outer class's type variable.

import java.util.Set;

public class Issue2294<V> {
    V get() {
        return null;
    }

    class Inner extends Issue2294<Set<V>> {
        @Override
        Set<V> get() {
            return null;
        }
    }
}
