// The SameLen Checker crashed on `==` between a value of a type variable and a String literal.

public class EisopIssue2853 {
    static <T extends String> boolean literal(T t) {
        return t == "a";
    }

    static <T extends String> boolean variable(T t, String s) {
        return t == s;
    }

    static <T extends Integer> int arithmetic(T t) {
        return t + 1 < t - 1 ? t * 2 : t / 2;
    }
}
