// Operations on values of a type-variable type, which crashed the Value and Index Checkers.

import java.util.List;

public class EisopIssue2900 {
    <X extends String> int length(X x) {
        return x.length();
    }

    <X extends Character> boolean charCompare(X x) {
        return x == 'a';
    }

    <X extends Short> boolean shortCompare(X x) {
        return x < 3;
    }

    int capture(List<? extends String> l) {
        return l.get(0).length();
    }

    static class Inner<A> {
        class Deep<B> {
            B dt() {
                throw new Error();
            }
        }

        static <X extends String> int innerClass(Inner<X>.Deep<X> d) {
            return d.dt().length();
        }
    }
}
