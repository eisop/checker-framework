// The least upper bound of a list of the capture of a ? extends wildcard and of a list of the
// capture of a ? super wildcard is List<? extends Object>, not either of the two captures.

import org.checkerframework.checker.mustcall.qual.Owning;

import java.util.List;
import java.util.function.Supplier;

public class EisopIssue2806 {
    static class Elem {}

    interface I {}

    interface J {}

    static class K implements I, J {}

    static class C<X extends I & J> {}

    static class Box<R> {
        Box(Supplier<? extends R> s, R r) {}
    }

    static <R> R pick(Supplier<? extends R> s, R r) {
        return r;
    }

    static <R> R pickReversed(R r, Supplier<? extends R> s) {
        return r;
    }

    static <R> R pickOwning(@Owning R s, R r) {
        return r;
    }

    static List<? extends Elem> extendsElem() {
        throw new Error();
    }

    static C<? extends K> extendsK() {
        throw new Error();
    }

    void methodReference(List<? super Elem> su) {
        pick(EisopIssue2806::extendsElem, su);
    }

    void lambda(List<? super Elem> su) {
        pick(() -> extendsElem(), su);
    }

    void reversed(List<? super Elem> su) {
        pickReversed(su, EisopIssue2806::extendsElem);
    }

    void assignment(List<? super Elem> su) {
        List<?> l = pick(EisopIssue2806::extendsElem, su);
    }

    void constructor(List<? super Elem> su) {
        new Box<>(EisopIssue2806::extendsElem, su);
    }

    void array(List<? super Elem[]> su) {
        pick(EisopIssue2806::extendsElem, su);
    }

    <T> void typeVariable(List<? super T> su) {
        pick(EisopIssue2806::extendsElem, su);
    }

    void intersection(C<? super K> su) {
        pick(EisopIssue2806::extendsK, su);
    }

    void noMethodReference(List<? extends Elem> ex, List<? super Elem> su) {
        pickOwning(ex, su);
    }
}
