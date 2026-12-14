// With EisopIssue2746HeaderLib.java: a simple name of an inherited member class in the header of a
// class in another compilation unit has the annotated superclass as enclosing type.
//
// This client must sort before EisopIssue2746HeaderLib.java so the per-directory test checks the
// client before the library. The regression previously appeared only in that order.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue2746HeaderClient {
    void use(EisopIssue2746HeaderLib lib) {
        // :: error: (assignment.type.incompatible)
        EisopIssue2746HeaderLibSource<EisopIssue2746HeaderLibOuter<String>.Inner> src = lib.new N();
        // :: error: (assignment.type.incompatible)
        List<EisopIssue2746HeaderLibOuter<String>.Inner> list = lib.new L();
        EisopIssue2746HeaderLibSource<EisopIssue2746HeaderLibOuter<@Nullable String>.Inner> ok =
                lib.new N();
        List<EisopIssue2746HeaderLibOuter<@Nullable String>.Inner> okList = lib.new L();
    }
}
