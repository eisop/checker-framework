// The explicit type arguments of a method reference with a raw type before :: are checked against
// the bounds of the method's type parameters that refer to no type variable.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Consumer;

public class EisopIssue2921<T> {
    <U extends @NonNull Object> void unused() {}

    <U extends T> void classBound() {}

    <U, V extends U> void methodBound() {}

    // :: error: (type.argument.type.incompatible)
    Consumer<EisopIssue2921<String>> raw = EisopIssue2921::<@Nullable String>unused;

    // :: error: (type.argument.type.incompatible)
    Consumer<EisopIssue2921<String>> written = EisopIssue2921<String>::<@Nullable String>unused;

    Consumer<EisopIssue2921<String>> rawValid = EisopIssue2921::<String>unused;

    // Bounds that refer to a type variable are not checked for a raw type before ::.
    Consumer<EisopIssue2921<@Nullable String>> rawClassBound =
            EisopIssue2921::<@Nullable String>classBound;

    Consumer<EisopIssue2921<String>> rawMethodBound =
            EisopIssue2921::<@Nullable Object, @Nullable String>methodBound;
}
