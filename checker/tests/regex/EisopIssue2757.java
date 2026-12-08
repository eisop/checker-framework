import org.checkerframework.checker.regex.qual.RegexBottom;

import java.util.function.Consumer;

class EisopIssue2757 {
    static void takeSuper(Consumer<? super String> s) {}

    static void takeExtends(Consumer<? extends String> s) {}

    static void takeExact(Consumer<String> s) {}

    static void takeBottom(Consumer<@RegexBottom String> s) {}

    static void use(String s) {}

    void implicit(boolean b) {
        takeSuper(x -> x.length());
        takeSuper(b ? x -> x.length() : x -> {});
        takeExtends(x -> x.length());
        takeExact(x -> x.length());
        takeBottom(x -> x.length());
        takeSuper(EisopIssue2757::use);
    }

    void explicit() {
        takeSuper((String x) -> x.length());
        // :: error: (type.invalid.annotations.on.location)
        takeSuper((@RegexBottom String x) -> x.length());
    }
}
