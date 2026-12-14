// The qualifier polymorphism of PolyResolverChecker overrides only the two-argument resolve for
// member references, calls super, and makes the result of every member reference @Untainted.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.HasQualifierParameter;

public class PolyResolverOverride {
    static @Tainted String source() {
        return "s";
    }

    interface Result {
        @Untainted String get();
    }

    // Accepted only if the override runs for a method reference.
    Result result = PolyResolverOverride::source;

    static class Plain {
        Plain() {}
    }

    interface UntaintedPlainFactory {
        @Untainted Plain make();
    }

    // Accepted only if the override runs for a constructor reference.
    UntaintedPlainFactory plain = Plain::new;

    // With the override calling super, the annotation written on the constructed type still
    // resolves the polymorphic bound of the type parameter of the constructor.
    @HasQualifierParameter(Tainted.class)
    static class Q {
        <U extends Q> Q() {}
    }

    interface TaintedQFactory {
        @Tainted Q make();
    }

    TaintedQFactory valid = @Tainted Q::<@Tainted Q>new;

    // :: error: (type.argument.type.incompatible)
    TaintedQFactory invalid = @Tainted Q::<@Untainted Q>new;
}
