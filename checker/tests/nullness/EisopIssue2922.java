// An explicit type argument that is not a valid type is reported as invalid, but not also as
// outside the bound of its type parameter. The other checks of the invocation still apply.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue2922 {
    static <T extends List<@NonNull String>> void takeBound() {}

    static <T extends List<@NonNull String>> void takeArg(Object o) {}

    <T extends List<@NonNull String>> EisopIssue2922() {}

    EisopIssue2922(int i) {}

    // :: error: (type.invalid.conflicting.annos)
    Runnable r = EisopIssue2922::<List<@Nullable @NonNull String>>takeBound;

    void call() {
        // :: error: (type.invalid.conflicting.annos)
        EisopIssue2922.<List<@Nullable @NonNull String>>takeBound();
        // :: error: (type.invalid.conflicting.annos)
        new <List<@Nullable @NonNull String>>EisopIssue2922();
        // :: error: (type.invalid.conflicting.annos)
        // :: error: (argument.type.incompatible)
        EisopIssue2922.<List<@Nullable @NonNull String>>takeArg(null);
        // A valid type argument outside the bound is still reported.
        // :: error: (type.argument.type.incompatible)
        EisopIssue2922.<List<@Nullable String>>takeBound();
    }
}
