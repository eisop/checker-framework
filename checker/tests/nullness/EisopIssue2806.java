// The least upper bound of a list of the capture of a ? extends wildcard and of a list of the
// capture of a ? super wildcard is List<? extends Object>, with the type arguments of both lists.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Supplier;

public class EisopIssue2806 {
    static class Elem {}

    static <R> R pick(Supplier<? extends R> s, @Nullable R r) {
        throw new Error();
    }

    static <R> R pickArguments(R s, @Nullable R r) {
        throw new Error();
    }

    static List<? extends Elem> extendsElem() {
        throw new Error();
    }

    static List<? extends @Nullable Elem> extendsNullableElem() {
        throw new Error();
    }

    static List<? super @Nullable Elem> superNullableElem() {
        throw new Error();
    }

    void superArgument(List<? super Elem> su) {
        pick(EisopIssue2806::extendsElem, su);
    }

    void nullableElements(List<? super Elem> su) {
        pick(EisopIssue2806::extendsNullableElem, su);
    }

    void extendsArgument(List<? extends @Nullable Object> ex) {
        pick(EisopIssue2806::superNullableElem, ex);
    }

    void arguments(List<? super @Nullable Elem> su, List<? extends @Nullable Object> ex) {
        pickArguments(su, ex);
    }
}
