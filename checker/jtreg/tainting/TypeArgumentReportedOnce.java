/*
 * @test
 * @summary An invalid type argument in a cast or class instance creation that is also the value
 * of an assignment, argument, or return is reported once.
 * @compile/fail/ref=TypeArgumentReportedOnce.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker TypeArgumentReportedOnce.java
 */

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings("unchecked")
public class TypeArgumentReportedOnce {
    static class G<T extends @Untainted Object> {}

    static <U> U id(U u) {
        return u;
    }

    void use(Object o) {
        Object a = new ArrayList<G<@Tainted String>>();
        Object b = (List<G<@Tainted String>>) o;
        Object c = (G<@Tainted String>) o;
        Object e = new G<@Tainted String>();
        id((G<@Tainted String>) o);
        a = (G<@Tainted String>) o;
    }

    Object r(Object o) {
        return (G<@Tainted String>) o;
    }
}
