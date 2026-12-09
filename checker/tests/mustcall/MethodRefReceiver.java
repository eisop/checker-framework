// The receiver of a method reference is treated as the receiver of a method invocation is: the
// referenced method cannot take ownership of its receiver, so its receiver type is not checked.

import org.checkerframework.checker.mustcall.qual.InheritableMustCall;
import org.checkerframework.checker.mustcall.qual.MustCall;
import org.checkerframework.checker.mustcall.qual.MustCallUnknown;
import org.checkerframework.checker.mustcall.qual.Owning;

import java.io.InputStream;

class MethodRefReceiver {

    interface Fn<T extends @MustCallUnknown Object> {
        int apply(T t);
    }

    interface Supp {
        int get();
    }

    interface MakeFn<T extends @MustCallUnknown Object> {
        T make();
    }

    @InheritableMustCall("close")
    static class Resource {
        int read() {
            return 0;
        }

        void close() {}

        void self() {
            int h = hashCode() + this.hashCode() + super.hashCode();
            Supp a = this::hashCode;
            Supp b = super::hashCode;
            Supp c = this::read;
            Supp d = () -> this.hashCode();
            Supp e = () -> hashCode();
        }
    }

    static class SubResource extends Resource {
        void sub() {
            int h = super.hashCode() + super.read();
            Supp a = super::hashCode;
            Supp b = super::read;
        }
    }

    @Owning Resource field = new Resource();

    void invocations(@Owning Resource param, InputStream in) {
        Resource local = new Resource();
        int h = param.hashCode() + local.hashCode() + field.hashCode() + in.hashCode();
    }

    void otherTypes(@Owning @MustCall("other") Object other, @Owning @MustCallUnknown Object top) {
        int h = other.hashCode() + top.hashCode();
        Supp a = other::hashCode;
        Supp b = top::hashCode;
    }

    void unbound() {
        Fn<Resource> a = Object::hashCode;
        Fn<Resource> b = Resource::hashCode;
        Fn<Resource> c = Resource::read;
        Fn<InputStream> d = Object::hashCode;
        Fn<@MustCall("other") Object> e = Object::hashCode;
        Fn<@MustCallUnknown Object> f = Object::hashCode;
        Fn<? super Resource> g = Object::hashCode;
    }

    <T extends Resource> void typeVariable(T t) {
        int h = t.hashCode();
        Fn<T> a = Object::hashCode;
        Fn<T> b = Resource::read;
        Supp c = t::hashCode;
    }

    void bound(@Owning Resource param, InputStream in) {
        Resource local = new Resource();
        Supp a = param::hashCode;
        Supp b = local::hashCode;
        Supp c = field::hashCode;
        Supp d = local::read;
        Supp e = in::hashCode;
    }

    void lambdas(@Owning Resource param) {
        Resource local = new Resource();
        Fn<Resource> a = x -> x.hashCode();
        Supp b = () -> param.hashCode();
        Supp c = () -> local.hashCode();
        Supp d = () -> field.hashCode();
    }

    // Only the receiver check is skipped; the other checks of a method reference remain.

    static int take(@Owning @MustCall({}) Object o) {
        return 0;
    }

    @MustCall({}) Resource noObligation() {
        // :: error: (return.type.incompatible)
        return new Resource();
    }

    void otherChecks(@Owning Resource param) {
        // :: error: (methodref.param.invalid)
        Fn<Resource> a = MethodRefReceiver::take;
        // :: error: (methodref.return.invalid)
        MakeFn<@MustCall({}) Resource> b = Resource::new;
        MakeFn<@MustCall({}) Resource> c = this::noObligation;
    }
}
