// An assignment to a generic field is checked against the field's type as a member of the receiver,
// also if the field's class comes earlier in the file than the assignment.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

public class EisopIssue2708 {
    static class Holder {
        List<@NonNull String> f = new ArrayList<>();
    }

    static class Box<X extends @Nullable Object> {
        X f;

        Box(X g) {
            this.f = g;
        }
    }

    void missed() {
        Holder h = new Holder();
        List<@Nullable String> l = new ArrayList<>();
        l.add(null);
        // :: error: (assignment.type.incompatible)
        h.f = l;
    }

    void refused(Box<@Nullable String> b, @Nullable String s) {
        b.f = s;
    }
}
