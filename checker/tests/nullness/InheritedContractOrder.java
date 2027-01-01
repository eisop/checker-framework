// If a method overrides several methods that have a contract, a contract in a subtype takes
// precedence over one in its supertypes, no matter in which order the supertypes are written.

import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;

public class InheritedContractOrder {
    interface General {
        @EnsuresNonNullIf(expression = "#1", result = true)
        boolean test(@Nullable Object a, @Nullable Object b);
    }

    interface Specific extends General {
        @Override
        @EnsuresNonNullIf(
                expression = {"#1", "#2"},
                result = true)
        boolean test(@Nullable Object a, @Nullable Object b);
    }

    static class Base implements General {
        @Override
        @EnsuresNonNullIf(
                expression = {"#1", "#2"},
                result = true)
        public boolean test(@Nullable Object a, @Nullable Object b) {
            return a != null && b != null;
        }
    }

    static class Middle extends Base {}

    static class RedundantInterface extends Middle implements General {
        @Override
        public boolean test(@Nullable Object a, @Nullable Object b) {
            return a != null && b != null;
        }
    }

    static class GeneralFirst implements General, Specific {
        @Override
        public boolean test(@Nullable Object a, @Nullable Object b) {
            return a != null && b != null;
        }
    }

    static class SpecificFirst implements Specific, General {
        @Override
        public boolean test(@Nullable Object a, @Nullable Object b) {
            return a != null && b != null;
        }
    }

    static void redundantInterface(RedundantInterface r, @Nullable Object x, @Nullable Object y) {
        if (r.test(x, y)) {
            x.toString();
            y.toString();
        }
    }

    static void interfaceOrder(
            GeneralFirst generalFirst,
            SpecificFirst specificFirst,
            @Nullable Object x,
            @Nullable Object y) {
        if (generalFirst.test(x, y)) {
            x.toString();
            y.toString();
        }
        if (specificFirst.test(x, y)) {
            x.toString();
            y.toString();
        }
    }

    // `Object` is a supertype of every interface, but less specific than any other class.

    interface Marker {}

    static class EqualsBase {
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

    static class EqualsMiddle extends EqualsBase {}

    static class EqualsSub extends EqualsMiddle implements Marker {
        @Override
        public boolean equals(@Nullable Object o) {
            return field != null && o != null;
        }

        @Override
        public int hashCode() {
            return 0;
        }
    }

    static void equalsMethod(EqualsSub sub, @Nullable Object o) {
        if (sub.equals(o)) {
            sub.field.toString();
            o.toString();
        }
    }
}
