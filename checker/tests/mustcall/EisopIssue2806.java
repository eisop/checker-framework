// The argument su of pick is the capture of a ? super wildcard, whose lower bound is a declared
// type, while the lower bound of the capture of a ? extends wildcard is the null type.

import java.util.List;
import java.util.function.Supplier;

public class EisopIssue2806 {
    static class Elem {}

    static <R> R pick(Supplier<? extends R> s, R r) {
        return r;
    }

    static <R> R pickReversed(R r, Supplier<? extends R> s) {
        return r;
    }

    static List<? extends Elem> extendsElem() {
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
}
