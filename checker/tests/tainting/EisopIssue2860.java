// The type arguments written inside an explicit method type argument are validated.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

public class EisopIssue2860 {
    static class G<T extends @Untainted Object> {}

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
}
