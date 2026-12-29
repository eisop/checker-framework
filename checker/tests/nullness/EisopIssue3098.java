// The KeyFor analysis of a method must not be skipped if the method implicitly calls a method with
// a contract: `iterator()` in an enhanced for loop, or `close()` in a try-with-resources statement.

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

class EisopIssue3098 {
    static final String KEY = "key";
    static final Map<String, Object> map = new HashMap<>();

    static class Resource implements AutoCloseable {
        @Override
        @EnsuresKeyFor(value = "EisopIssue3098.KEY", map = "EisopIssue3098.map")
        public void close() {
            map.put(KEY, "value");
        }
    }

    static class Elements implements Iterable<String> {
        @Override
        @EnsuresKeyFor(value = "EisopIssue3098.KEY", map = "EisopIssue3098.map")
        public Iterator<String> iterator() {
            map.put(KEY, "value");
            return Collections.emptyIterator();
        }
    }

    static class PlainResource implements AutoCloseable {
        @Override
        public void close() {}
    }

    void declaredResource() {
        try (Resource r = new Resource()) {}
        map.get(KEY).toString();
    }

    void loop(Elements elements) {
        for (String s : elements) {
            map.get(KEY).toString();
        }
    }

    <E extends Elements> void loopOverTypeVariable(E elements) {
        for (String s : elements) {
            map.get(KEY).toString();
        }
    }

    void noContract(List<String> list, String[] array) {
        try (PlainResource r = new PlainResource()) {}
        for (String s : list) {}
        for (String s : array) {}
        // :: error: (dereference.of.nullable)
        map.get(KEY).toString();
    }
}
