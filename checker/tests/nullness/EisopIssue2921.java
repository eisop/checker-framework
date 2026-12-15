// The explicit type arguments of a method reference with a raw type before :: are checked against
// the bounds of the method's type parameters that refer to no type parameter of the class, with
// the explicit type arguments substituted for the method's type parameters.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Consumer;

public class EisopIssue2921<T> {
    <U extends @NonNull Object> void unused() {}

    <U extends T> void classBound() {}

    <U, V extends U> void methodBound() {}

    <U extends Comparable<U>> void fBound() {}

    <U extends T, V extends U> void transitive() {}

    <U extends T, V extends @NonNull U> void annotatedTransitive() {}

    // :: error: (type.argument.type.incompatible)
    Consumer<EisopIssue2921<String>> raw = EisopIssue2921::<@Nullable String>unused;

    // :: error: (type.argument.type.incompatible)
    Consumer<EisopIssue2921<String>> written = EisopIssue2921<String>::<@Nullable String>unused;

    Consumer<EisopIssue2921<String>> rawValid = EisopIssue2921::<String>unused;

    // A bound that refers to a type parameter of the class is not checked for a raw type before ::.
    Consumer<EisopIssue2921<@Nullable String>> rawClassBound =
            EisopIssue2921::<@Nullable String>classBound;

    // A bound that refers to a type parameter of the method is checked with the explicit type
    // arguments substituted, as for a written type before ::.
    Consumer<EisopIssue2921<String>> rawMethodBound =
            EisopIssue2921::<@Nullable Object, @Nullable String>methodBound;

    Consumer<EisopIssue2921<String>> rawMethodBoundBad =
            // :: error: (type.argument.type.incompatible)
            EisopIssue2921::<@NonNull Object, @Nullable String>methodBound;

    Consumer<EisopIssue2921<String>> writtenMethodBoundBad =
            // :: error: (type.argument.type.incompatible)
            EisopIssue2921<String>::<@NonNull Object, @Nullable String>methodBound;

    Consumer<EisopIssue2921<String>> rawFBound = EisopIssue2921::<String>fBound;

    // :: error: (type.argument.type.incompatible)
    Consumer<EisopIssue2921<String>> rawFBoundBad = EisopIssue2921::<@Nullable String>fBound;

    // A bound that refers to a type parameter of the method whose bound refers to a type parameter
    // of the class is checked: the explicit type argument replaces the method's type parameter.
    Consumer<EisopIssue2921<String>> rawTransitive = EisopIssue2921::<String, String>transitive;

    Consumer<EisopIssue2921<String>> rawTransitiveBad =
            // :: error: (type.argument.type.incompatible)
            EisopIssue2921::<String, @Nullable String>transitive;

    // The same with an annotated use of the method's type parameter in the bound.
    Consumer<EisopIssue2921<String>> rawAnnotatedTransitive =
            EisopIssue2921::<String, String>annotatedTransitive;

    Consumer<EisopIssue2921<String>> rawAnnotatedTransitiveBad =
            // :: error: (type.argument.type.incompatible)
            EisopIssue2921::<String, @Nullable String>annotatedTransitive;

    Consumer<EisopIssue2921<String>> writtenAnnotatedTransitive =
            EisopIssue2921<String>::<String, String>annotatedTransitive;

    Consumer<EisopIssue2921<String>> writtenAnnotatedTransitiveBad =
            // :: error: (type.argument.type.incompatible)
            EisopIssue2921<String>::<String, @Nullable String>annotatedTransitive;
}
