// An assignment to a generic field is checked against the field's type as a member of the receiver,
// also if the field's class comes earlier in the file than the assignment; see also
// EisopIssue2708ClassesLast.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

class EisopIssue2708Holder {
    List<@NonNull String> f = new ArrayList<>();
}

class EisopIssue2708Box<X extends @Nullable Object> {
    X f;

    EisopIssue2708Box(X g) {
        this.f = g;
    }
}

public class EisopIssue2708 {
    void missed() {
        EisopIssue2708Holder h = new EisopIssue2708Holder();
        List<@Nullable String> l = new ArrayList<>();
        l.add(null);
        // :: error: (assignment.type.incompatible)
        h.f = l;
    }

    void refused(EisopIssue2708Box<@Nullable String> b, @Nullable String s) {
        b.f = s;
    }
}
