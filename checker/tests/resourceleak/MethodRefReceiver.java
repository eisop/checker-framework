// The Resource Leak Checker accepts the receiver of a method reference as it accepts the receiver
// of a method invocation, and still tracks the obligation of the receiver expression.

import org.checkerframework.checker.calledmethods.qual.EnsuresCalledMethods;
import org.checkerframework.checker.mustcall.qual.InheritableMustCall;
import org.checkerframework.checker.mustcall.qual.MustCallUnknown;
import org.checkerframework.checker.mustcall.qual.Owning;

@InheritableMustCall("close")
class MethodRefReceiver {

    interface Fn<T extends @MustCallUnknown Object> {
        int apply(T t);
    }

    interface Supp {
        int get();
    }

    @InheritableMustCall("close")
    static class Resource {
        int read() {
            return 0;
        }

        void close() {}

        void self() {
            Supp a = this::hashCode;
            Supp b = super::hashCode;
            Supp c = this::read;
        }
    }

    final @Owning Resource field = new Resource();

    @EnsuresCalledMethods(value = "this.field", methods = "close")
    void close() {
        field.close();
    }

    void unbound() {
        Fn<Resource> a = Object::hashCode;
        Fn<Resource> b = Resource::hashCode;
        Fn<Resource> c = Resource::read;
    }

    void boundClosed(@Owning Resource param) {
        Resource local = new Resource();
        int h = param.hashCode() + local.hashCode() + field.hashCode();
        Supp a = param::hashCode;
        Supp b = local::hashCode;
        Supp c = field::hashCode;
        Supp d = local::read;
        param.close();
        local.close();
    }

    void boundNotClosed() {
        // :: error: (required.method.not.called)
        Resource local = new Resource();
        Supp a = local::hashCode;
    }

    void boundNew() {
        // :: error: (required.method.not.called)
        Supp a = new Resource()::hashCode;
        // :: error: (required.method.not.called)
        int h = new Resource().hashCode();
    }
}
