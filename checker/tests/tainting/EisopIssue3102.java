// An annotation before a qualified type name applies to the leftmost type, also if the inner class
// has both an annotation and type arguments.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

class EisopIssue3102 {
    static class Base<T> {
        class Inner<U> {
            class Deep<V> {}
        }

        class Plain {}
    }

    static class Sub extends Base<String> {}

    @Tainted Sub.@Untainted Inner<String> parameterized;

    @Untainted Sub.@Tainted Inner<String> taintedInner;

    @Tainted Sub.@Untainted Inner<String>[] array;

    @Tainted Sub.@Untainted Inner<String>.@Untainted Deep<String> deep;

    @Tainted Sub.@Untainted Plain plain;

    void use(@Tainted Sub.@Untainted Inner<String> param) {
        @Untainted Object o = parameterized;
        // :: error: (assignment.type.incompatible)
        o = taintedInner;
        o = array[0];
        o = deep;
        o = plain;
        o = param;
        @Tainted Sub.@Untainted Inner<String> local = parameterized;
        o = local;
        // :: error: (assignment.type.incompatible)
        parameterized = taintedInner;
    }
}
