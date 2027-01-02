// @below-java16-jdk-skip-test
// A side effect cannot change the value of a compiler-generated accessor of a record component, but
// that of an explicit accessor.

import org.checkerframework.dataflow.qual.Pure;

import java.util.Map;

record EisopIssue3013Records(Map<String, Integer> map, String key) {

    static int count = 0;
    static EisopIssue3013Records current = new EisopIssue3013Records(Map.of(), "");

    @Pure
    public String key() {
        return key + count;
    }

    @Pure
    static EisopIssue3013Records getCurrent() {
        return current;
    }

    static void test(EisopIssue3013Records r, String k) {
        // `count++` is a side effect of a later argument.
        r.map().put(k, count++);
        r.map().get(k).toString();
        r.map().put(r.key(), 1);
        // :: error: (dereference.of.nullable)
        r.map().get(r.key()).toString();
        getCurrent().map().put(k, 1);
        // :: error: (dereference.of.nullable)
        getCurrent().map().get(k).toString();
    }
}
