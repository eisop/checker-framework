// An anonymous class creation with conflicting annotations is reported, not a crash.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

public class AnonymousConflictingAnnos {
    static class H<T> {}

    interface I {}

    void use() {
        // :: error: (type.invalid.conflicting.annos)
        Object a = new @Tainted @Untainted H<String>() {};
        // :: error: (type.invalid.conflicting.annos)
        Object b = new @Tainted @Untainted I() {};
        Object d = new @Untainted I() {};
    }
}
