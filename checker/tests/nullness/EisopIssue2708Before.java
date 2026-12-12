// The classes of the fields come after the assignments in this file; see EisopIssue2708.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

public class EisopIssue2708Before {
    void missed() {
        Holder2708 h = new Holder2708();
        List<@Nullable String> l = new ArrayList<>();
        // :: error: (assignment.type.incompatible)
        h.f = l;
    }

    void refused(Box2708<@Nullable String> b, @Nullable String s) {
        b.f = s;
    }
}

class Holder2708 {
    List<String> f = new ArrayList<>();
}

class Box2708<X extends @Nullable Object> {
    X f;

    Box2708(X g) {
        this.f = g;
    }
}
