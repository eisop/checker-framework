// An annotation before a qualified type name applies to the leftmost type, also if the inner class
// has both an annotation and type arguments.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

class EisopIssue3102 {
    static class Base<T> {
        class Inner<U> {}

        class Plain {}
    }

    static class Sub extends Base<String> {}

    @Tainted Sub.@Untainted Inner<String> parameterized;

    @Tainted Sub.@Untainted Plain plain;

    void use() {
        @Untainted Object o = parameterized;
        o = plain;
    }
}
