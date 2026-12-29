// `m()`, `this.m()`, and `Outer.this.m()` are the same expression if they have the same receiver.

import org.checkerframework.dataflow.qual.Pure;

import java.util.Optional;

public class SameExpressionInheritedReceiver {
    abstract static class Super {
        @Pure
        abstract Optional<String> m();
    }

    abstract static class Sub extends Super {
        int implicitThenThis() {
            // :: warning: (prefer.map.and.orelse)
            return m().isPresent() ? this.m().get().length() : 0;
        }

        int thisThenImplicit() {
            // :: warning: (prefer.map.and.orelse)
            return this.m().isPresent() ? m().get().length() : 0;
        }

        class Inner {
            int implicitThenOuter() {
                // :: warning: (prefer.map.and.orelse)
                return m().isPresent() ? Sub.this.m().get().length() : 0;
            }
        }

        abstract class InnerSuper extends Super {
            int outerThenThis() {
                // :: error: (method.invocation.invalid)
                return Sub.this.m().isPresent() ? m().get().length() : 0;
            }
        }
    }
}
