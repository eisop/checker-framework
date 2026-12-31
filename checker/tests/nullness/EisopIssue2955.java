// The parameter and return types of a method reference and of its functional interface are
// compared with the expressions of their dependent type annotations standardized, so "map" and
// "this.map" denote the same type.

import org.checkerframework.checker.nullness.qual.KeyFor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2955 {
    Map<String, String> map = new HashMap<>();
    Map<String, String> otherMap = new HashMap<>();
    static Map<String, String> smap = new HashMap<>();

    <U> U gid(U u) {
        return u;
    }

    List<@KeyFor("map") String> id(List<@KeyFor("map") String> l) {
        return l;
    }

    List<@KeyFor("this.map") String> idThis(List<@KeyFor("this.map") String> l) {
        return l;
    }

    static List<@KeyFor("smap") String> sid(List<@KeyFor("smap") String> l) {
        return l;
    }

    static <U> U sgid(U u) {
        return u;
    }

    void take(Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f) {}

    void boundToThis() {
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f1 = this::id;
        Function<List<@KeyFor("this.map") String>, List<@KeyFor("this.map") String>> f2 = this::id;
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f3 = this::idThis;
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f4 = this::gid;
        Function<List<@KeyFor("this.map") String>, List<@KeyFor("this.map") String>> f5 =
                this::<List<@KeyFor("map") String>>gid;
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f6 =
                this::<List<@KeyFor("this.map") String>>gid;
    }

    void differentMaps() {
        Function<List<@KeyFor("otherMap") String>, List<@KeyFor("map") String>> f1 =
                // :: error: (methodref.param.invalid)
                this::id;
        Function<List<@KeyFor("map") String>, List<@KeyFor("otherMap") String>> f2 =
                // :: error: (methodref.return.invalid)
                this::id;
        Function<List<@KeyFor("this.otherMap") String>, List<@KeyFor("this.otherMap") String>> f3 =
                // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
                this::<List<@KeyFor("map") String>>gid;
    }

    void boundToExpression(EisopIssue2955 other) {
        Function<List<@KeyFor("other.map") String>, List<@KeyFor("other.map") String>> f1 =
                other::id;
        Function<List<@KeyFor("other.map") String>, List<@KeyFor("other.map") String>> f2 =
                other::idThis;
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f3 =
                // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
                other::id;
        Function<List<@KeyFor("other.map") String>, List<@KeyFor("other.map") String>> f4 =
                // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
                this::id;
    }

    void staticMethods() {
        Function<List<@KeyFor("smap") String>, List<@KeyFor("smap") String>> f1 =
                EisopIssue2955::sid;
        Function<List<@KeyFor("EisopIssue2955.smap") String>, List<@KeyFor("smap") String>> f2 =
                EisopIssue2955::sid;
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f3 =
                EisopIssue2955::sgid;
        Function<List<@KeyFor("this.map") String>, List<@KeyFor("this.map") String>> f4 =
                EisopIssue2955::<List<@KeyFor("map") String>>sgid;
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f5 =
                // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
                EisopIssue2955::sid;
    }

    // The receiver of an unbound method reference is the first argument of the function, which no
    // expression at the method reference denotes.
    void unbound() {
        BiFunction<EisopIssue2955, List<@KeyFor("map") String>, List<String>> f1 =
                // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
                EisopIssue2955::id;
        BiFunction<EisopIssue2955, List<String>, List<String>> f2 = EisopIssue2955::gid;
        BiFunction<EisopIssue2955, List<@KeyFor("map") String>, List<@KeyFor("this.map") String>>
                f3 = EisopIssue2955::gid;
    }

    void constructors() {
        Supplier<List<@KeyFor("map") String>> f1 = ArrayList<@KeyFor("map") String>::new;
        Supplier<List<@KeyFor("this.map") String>> f2 = ArrayList<@KeyFor("map") String>::new;
        Supplier<List<@KeyFor("map") String>> f3 = ArrayList::new;
        Function<List<@KeyFor("map") String>, List<@KeyFor("this.map") String>> f4 = ArrayList::new;
        Supplier<List<@KeyFor("otherMap") String>> f5 =
                // :: error: (methodref.return.invalid)
                ArrayList<@KeyFor("map") String>::new;
    }

    Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> returned() {
        return this::idThis;
    }

    Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> returnedLambda() {
        return (List<@KeyFor("map") String> l) -> l;
    }

    void otherTargetTypes(EisopIssue2955 other) {
        // JavaParser reads `(T) this::id` as `((T) this)::id`, so use parentheses.
        Object o1 = (Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>>) (this::id);
        Object o2 =
                (Function<List<@KeyFor("this.map") String>, List<@KeyFor("map") String>>)
                        (this::idThis);
        take(this::id);
        take(this::idThis);
        other.take(other::id);
        // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
        other.take(this::id);
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f1;
        f1 = this::id;
        f1 = this::idThis;
    }

    void lambdas() {
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f1 =
                (List<@KeyFor("map") String> l) -> l;
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f2 =
                (List<@KeyFor("this.map") String> l) -> l;
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f3 = l -> id(l);
        Function<List<@KeyFor("otherMap") String>, List<@KeyFor("map") String>> f4 =
                // :: error: (lambda.param.type.incompatible)
                (List<@KeyFor("map") String> l) -> l;
    }

    Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> shadowed(
            List<@KeyFor("map") String> keys) {
        Map<String, String> map = new HashMap<>();
        // The return type is about the field, not the local variable.
        // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
        return this::<List<@KeyFor("map") String>>gid;
    }

    static class KeyTaker {
        Map<String, String> map = new HashMap<>();

        KeyTaker(List<@KeyFor("this.map") String> l) {}

        // `this` is the new object, not the object that contains the constructor reference.
        void newObject() {
            // :: error: (methodref.param.invalid)
            Function<List<@KeyFor("map") String>, KeyTaker> f = KeyTaker::new;
        }
    }

    class Inner {
        Inner(List<@KeyFor("EisopIssue2955.this.map") String> l) {}
    }

    void constructorParameters() {
        // :: error: (methodref.param.invalid)
        Function<List<@KeyFor("map") String>, KeyTaker> f1 = KeyTaker::new;
        Function<List<@KeyFor("map") String>, Inner> f2 = Inner::new;
        // :: error: (methodref.param.invalid)
        Function<List<@KeyFor("otherMap") String>, Inner> f3 = Inner::new;
    }

    static class Sub extends EisopIssue2955 {
        void superReference() {
            Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f1 = super::id;
            Function<List<@KeyFor("this.map") String>, List<@KeyFor("map") String>> f2 =
                    super::idThis;
        }
    }
}
