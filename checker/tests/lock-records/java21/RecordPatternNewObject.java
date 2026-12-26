// @below-java21-jdk-skip-test

// `new Box<>("s")` has type `Box<@NewObject String>`. `@NewObject` is not permitted on a local
// variable, so a pattern variable does not get it from its record component.

public class RecordPatternNewObject {
    record Box<T>(T t) {}

    static void m(String other) {
        var b = new Box<>("s");
        if (b instanceof Box(var t)) {
            t = other;
        }
        if (b instanceof Box<String>(String t)) {
            t = other;
        }
        switch (b) {
            case Box(var t) -> t = other;
        }
    }
}
