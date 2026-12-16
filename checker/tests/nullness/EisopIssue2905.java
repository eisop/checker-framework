// Test case for EISOP issue 2905:
// https://github.com/eisop/checker-framework/issues/2905

import org.checkerframework.checker.nullness.qual.KeyFor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2905 {
    Map<String, String> map = new HashMap<>();

    <U> void gm() {}

    <U> U gid(U u) {
        return u;
    }

    <U> EisopIssue2905() {}

    EisopIssue2905(int i) {}

    // A @KeyFor type argument is also reported as type.argument.type.incompatible, valid or not:
    // the lower bound of a type parameter U defaults to @UnknownKeyFor.
    void invalidExpressions() {
        // :: error: (expression.unparsable.type.invalid)
        this.<List<@KeyFor("nonexistent") String>>gm();
        // :: error: (expression.unparsable.type.invalid) :: error:
        // (type.argument.type.incompatible)
        this.<@KeyFor("nonexistent") String>gm();
        // :: error: (expression.unparsable.type.invalid) :: error:
        // (type.argument.type.incompatible)
        new <@KeyFor("nonexistent") String>EisopIssue2905();
        // :: error: (expression.unparsable.type.invalid) :: error:
        // (type.argument.type.incompatible)
        Runnable r = this::<@KeyFor("nonexistent") String>gm;
    }

    void standardized(List<@KeyFor("map") String> l) {
        List<@KeyFor("map") String> a = this.<List<@KeyFor("map") String>>gid(l);
        List<@KeyFor("this.map") String> b = this.<List<@KeyFor("map") String>>gid(l);
        List<@KeyFor("map") String> c = this.<List<@KeyFor("this.map") String>>gid(l);
        Function<List<@KeyFor("map") String>, List<@KeyFor("map") String>> f =
                this::<List<@KeyFor("map") String>>gid;
    }

    void local() {
        Map<String, String> m = new HashMap<>();
        List<@KeyFor("m") String> l = new ArrayList<>();
        List<@KeyFor("m") String> a = this.<List<@KeyFor("m") String>>gid(l);
        // :: error: (argument.type.incompatible)
        this.<List<@KeyFor("map") String>>gid(l);
        Supplier<String> s = () -> this.<List<@KeyFor("m") String>>gid(l).get(0);
    }
}
