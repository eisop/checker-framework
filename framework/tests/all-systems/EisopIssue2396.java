// A generic method invocation and a lambda as the operands of a conditional expression that is
// an argument whose parameter type is an inference variable.

class EisopIssue2396 {
    interface Opt<T> {
        boolean isPresent();
    }

    interface BR<T> {
        Opt<T> getValue();

        static <R> BR<R> unsatisfied() {
            throw new Error();
        }
    }

    static <K> K just(K k) {
        return k;
    }

    static <T> BR<T> lambdaFirst(Opt<T> body) {
        return just(body.isPresent() ? () -> body : BR.unsatisfied());
    }

    static <T> BR<T> lambdaSecond(Opt<T> body) {
        return just(body.isPresent() ? BR.unsatisfied() : () -> body);
    }

    static <T> BR<T> parenthesized(Opt<T> body) {
        return just((body.isPresent() ? (() -> body) : (BR.unsatisfied())));
    }

    static <T> BR<T> nested(Opt<T> body, boolean b) {
        return just(b ? (body.isPresent() ? BR.unsatisfied() : () -> body) : BR.unsatisfied());
    }

    static <T> BR<T> methodRef(Opt<T> body, boolean b) {
        return just(b ? BR.unsatisfied() : EisopIssue2396::<T>empty);
    }

    static <T> Opt<T> empty() {
        throw new Error();
    }
}
