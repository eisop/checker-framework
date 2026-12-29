// A lambda or method reference operand of a conditional expression in an assignment context gets
// the type arguments of the target type, as a lambda that is assigned directly does.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Supplier;

public class EisopIssue2310 {
    static @Nullable String find() {
        return null;
    }

    void m(boolean b) {
        Supplier<@Nullable String> direct = () -> find();
        Supplier<@Nullable String> viaConditional = b ? () -> find() : () -> "x";
        Supplier<@Nullable String> parenthesized = b ? (() -> find()) : (() -> "x");
        Supplier<@Nullable String> methodRef = b ? EisopIssue2310::find : () -> "x";
        Supplier<@Nullable String> falseBranch = b ? () -> "x" : () -> find();
        Supplier<@Nullable String> falseMethodRef = b ? () -> "x" : EisopIssue2310::find;
    }

    void nonNull(boolean b) {
        // :: error: (return.type.incompatible)
        Supplier<@NonNull String> viaConditional = b ? () -> find() : () -> "x";
        // :: error: (methodref.return.invalid)
        Supplier<@NonNull String> methodRef = b ? EisopIssue2310::find : () -> "x";
        // :: error: (return.type.incompatible)
        Supplier<@NonNull String> falseBranch = b ? () -> "x" : () -> find();
        // :: error: (methodref.return.invalid)
        Supplier<@NonNull String> falseMethodRef = b ? () -> "x" : EisopIssue2310::find;
    }
}
