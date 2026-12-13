// An assignment to a generic field is checked against the field's type as a member of the receiver,
// also if the field's class comes later in the file than the assignment; see also EisopIssue2708.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

public class EisopIssue2708ClassesLast {
    void missed() {
        EisopIssue2708LastHolder h = new EisopIssue2708LastHolder();
        List<@Nullable String> l = new ArrayList<>();
        l.add(null);
        // :: error: (assignment.type.incompatible)
        h.f = l;
    }

    void refused(EisopIssue2708LastBox<@Nullable String> b, @Nullable String s) {
        b.f = s;
    }
}

class EisopIssue2708LastHolder {
    List<@NonNull String> f = new ArrayList<>();
}

class EisopIssue2708LastBox<X extends @Nullable Object> {
    X f;

    EisopIssue2708LastBox(X g) {
        this.f = g;
    }
}
