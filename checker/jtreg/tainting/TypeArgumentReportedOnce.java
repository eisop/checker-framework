/*
 * @test
 * @summary An invalid type argument in a cast, class instance creation (also of an anonymous class),
 * variable, or return type, and conflicting annotations on the type of an anonymous class, are
 * reported once, also when another check looks at the same type.
 * @compile/fail/ref=TypeArgumentReportedOnce.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker TypeArgumentReportedOnce.java
 */

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

@SuppressWarnings("unchecked")
public class TypeArgumentReportedOnce {
    static class G<T extends @Untainted Object> {}

    static <U> U id(U u) {
        return u;
    }

    void use(Object o, boolean b, List<G<@Untainted String>> gs) {
        Object a = new ArrayList<G<@Tainted String>>();
        Object c = (List<G<@Tainted String>>) o;
        Object d = (G<@Tainted String>) o;
        Object e = new G<@Tainted String>();
        id((G<@Tainted String>) o);
        a = (G<@Tainted String>) o;
        Object f = b ? (G<@Tainted String>) o : null;
        Callable<Object> l = () -> (G<@Tainted String>) o;
        for (G<@Tainted String> g : gs) {}
    }

    Object r(Object o) {
        return (G<@Tainted String>) o;
    }

    G<@Tainted String> twoReturns(boolean b) {
        if (b) {
            return null;
        }
        return null;
    }

    interface I<T extends @Untainted Object> {}

    static class H<T> {}

    void anonymous() {
        Object x = new G<@Tainted String>() {};
        Object y = new I<@Tainted String>() {};
        Object z = new H<G<@Tainted String>>() {};
        Object v = new G<@Untainted String>() {};
        Object w = new @Tainted @Untainted I<@Untainted String>() {};
        Object u = new @Tainted @Untainted H<String>() {};
    }
}
