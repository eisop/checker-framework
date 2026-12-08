// The argument of pick is the capture of a ? super wildcard, whose lower bound is a declared type,
// an array type, or a type variable, while the lower bound of the capture of a ? extends wildcard
// is the null type.

import java.util.List;
import java.util.function.Supplier;

public class EisopIssue2806 {
    static class Elem {}

    static <R> R pick(Supplier<? extends R> s, R r) {
        return r;
    }

    static List<? extends Elem> extendsElem() {
        throw new Error();
    }

    static List<? extends Elem[]> extendsArray() {
        throw new Error();
    }

    static <T> List<? extends T> extendsT() {
        throw new Error();
    }

    void declared(List<? super Elem> su) {
        pick(EisopIssue2806::extendsElem, su);
    }

    void array(List<? super Elem[]> su) {
        pick(EisopIssue2806::extendsArray, su);
    }

    <T> void typeVariable(List<? super T> su) {
        pick(EisopIssue2806::<T>extendsT, su);
    }

    void lambda(List<? super Elem> su) {
        pick(() -> extendsElem(), su);
    }
}
