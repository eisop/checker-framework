// @below-java16-jdk-skip-test
// A side effect cannot change the value of a record component, but that of an explicit accessor.

import org.checkerframework.dataflow.qual.Pure;

import java.util.Map;

record EisopIssue3013Records(Map<String, Integer> map, String key) {

    static int count = 0;

    @Pure
    public String key() {
        return key + count;
    }

    static int compute() {
        return count++;
    }

    static void test(EisopIssue3013Records r, String k) {
        r.map().put(k, 1);
        r.map().get(k).toString();
        r.map().put(k, compute());
        r.map().get(k).toString();
        r.map().put(r.key(), 1);
        // :: error: (dereference.of.nullable)
        r.map().get(r.key()).toString();
    }

    static EisopIssue3013Records current = new EisopIssue3013Records(Map.of(), "");

    @Pure
    static EisopIssue3013Records get() {
        return current;
    }

    static void otherReceiver(String k) {
        get().map().put(k, 1);
        // :: error: (dereference.of.nullable)
        get().map().get(k).toString();
    }
}
