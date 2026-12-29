// @below-java9-jdk-skip-test

// The KeyFor analysis of a method must not be skipped if a try-with-resources statement closes an
// existing variable or field whose `close()` method has a contract.

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;

import java.util.HashMap;
import java.util.Map;

class EisopIssue3098ExistingResource {
    static final String KEY = "key";
    static final Map<String, Object> map = new HashMap<>();

    static class Resource implements AutoCloseable {
        @Override
        @EnsuresKeyFor(
                value = "EisopIssue3098ExistingResource.KEY",
                map = "EisopIssue3098ExistingResource.map")
        public void close() {
            map.put(KEY, "value");
        }
    }

    static class PlainResource implements AutoCloseable {
        @Override
        public void close() {}
    }

    final Resource field = new Resource();

    void variable(Resource r) {
        try (r) {}
        map.get(KEY).toString();
    }

    void field() {
        try (this.field) {}
        map.get(KEY).toString();
    }

    void noContract(PlainResource r) {
        try (r) {}
        // :: error: (dereference.of.nullable)
        map.get(KEY).toString();
    }
}
