// The type arguments written inside an explicit method type argument are validated.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2860 {
    static class G<T extends @Untainted Object> {
        class In {
            int m() {
                return 0;
            }

            <V> int im() {
                return 0;
            }
        }
    }

    EisopIssue2860() {}

    <U> EisopIssue2860(int i) {
        // :: error: (type.argument.type.incompatible)
        <G<@Tainted String>>this();
    }

    static class Sub extends EisopIssue2860 {
        <U> Sub() {}

        Sub(int i) {
            // :: error: (type.argument.type.incompatible)
            <G<@Tainted String>>super(i);
        }
    }

    static <X> void take(Function<X, Integer> f) {}

    <U> void gm() {}

    void m() {
        // :: error: (type.argument.type.incompatible)
        this.<G<@Tainted String>>gm();
        // :: error: (type.argument.type.incompatible)
        G<@Tainted String> g;
        // :: error: (type.argument.type.incompatible)
        this.<List<G<@Tainted String>>>gm();
        this.<G<@Untainted String>>gm();
    }

    // A qualified type with written enclosing type arguments, as an explicit type argument and
    // before ::.
    void qualified(G<@Untainted String>.In in) {
        // :: error: (type.argument.type.incompatible)
        this.<G<@Tainted String>.In>gm();
        this.<G<@Untainted String>.In>gm();
        // :: error: (type.argument.type.incompatible)
        take(G<@Tainted String>.In::m);
        take(G<@Untainted String>.In::m);
        // :: error: (type.argument.type.incompatible)
        Supplier<Integer> s = in::<G<@Tainted String>>im;
        // :: error: (type.argument.type.incompatible)
        boolean b = in instanceof G<@Tainted String>.In;
    }
}
