// A method reference to a method with a precondition is rejected: the precondition need not hold
// when the function is invoked. Here the equivalent lambda is rejected, too.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;

import java.util.function.Consumer;

interface RequiresFld {
    @RequiresNonNull("#1.fld")
    void run(EisopIssue2864 o);
}

public class EisopIssue2864 {
    @Nullable Object fld;

    @RequiresNonNull("fld")
    void req() {
        fld.toString();
    }

    @RequiresNonNull("#1.fld")
    static void reqParam(EisopIssue2864 other) {
        other.fld.toString();
    }

    void noPrecondition() {}

    void test() {
        // :: error: (contracts.precondition.methodref.invalid)
        Runnable bound = this::req;
        // :: error: (contracts.precondition.not.satisfied)
        Runnable lambda = () -> req();
        // :: error: (contracts.precondition.methodref.invalid)
        Consumer<EisopIssue2864> unbound = EisopIssue2864::req;
        // :: error: (contracts.precondition.methodref.invalid)
        Consumer<EisopIssue2864> staticRef = EisopIssue2864::reqParam;
        Runnable ok = this::noPrecondition;
        // The precondition of the functional interface method implies that of the referenced
        // method, but that is not checked yet: every precondition of a referenced method is
        // reported.
        // :: error: (contracts.precondition.methodref.invalid)
        RequiresFld interfacePrecondition = EisopIssue2864::reqParam;
    }
}
