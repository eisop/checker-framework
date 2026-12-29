// The receiver of `ifPresent` is @Present in the lambda, also if it is an unqualified call of an
// inherited method or of a method of an enclosing class.

import org.checkerframework.dataflow.qual.Pure;

import java.util.Optional;

public class IfPresentInheritedReceiver {
    abstract static class Super {
        @Pure
        abstract Optional<String> m();
    }

    abstract static class Sub extends Super {
        void inherited() {
            m().ifPresent(x -> m().get());
            this.m().ifPresent(x -> m().get());
            m().ifPresent(x -> this.m().get());
        }

        class Inner {
            void enclosing() {
                m().ifPresent(x -> m().get());
                m().ifPresent(x -> Sub.this.m().get());
            }
        }
    }
}
