// A method inherits the contract of the most specific method that it overrides, even if its class
// also implements an interface.

import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;

public class InheritedContractOrder {
    static class Base {
        @Nullable Object field;

        @Override
        @EnsuresNonNullIf(
                expression = {"field", "#1"},
                result = true)
        public boolean equals(@Nullable Object o) {
            return field != null && o != null;
        }

        @Override
        public int hashCode() {
            return 0;
        }
    }

    static class Middle extends Base {}

    interface Marker {}

    static class Sub extends Middle implements Marker {
        @Override
        public boolean equals(@Nullable Object o) {
            return field != null && o != null;
        }

        @Override
        public int hashCode() {
            return 0;
        }
    }

    static void test(Sub sub, @Nullable Object o) {
        if (sub.equals(o)) {
            sub.field.toString();
            o.toString();
        }
    }
}
