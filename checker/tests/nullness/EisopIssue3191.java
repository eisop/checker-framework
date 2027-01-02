// The value type of a map can be a wildcard with a nullable bound.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

import java.util.Map;

public class EisopIssue3191 {
    static int nullableBound(Map<String, ? extends @Nullable CharSequence> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            return m.get(k).length();
        }
        return 0;
    }

    static int nullableBoundOfKeySet(Map<String, ? extends @Nullable CharSequence> m) {
        int result = 0;
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            result += m.get(k).length();
        }
        return result;
    }

    static int unbounded(Map<String, ?> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            return m.get(k).hashCode();
        }
        return 0;
    }

    static int nonNullBound(Map<String, ? extends @NonNull CharSequence> m, String k) {
        if (m.containsKey(k)) {
            return m.get(k).length();
        }
        return 0;
    }

    static <V extends @Nullable CharSequence> V typeVariable(Map<String, ? extends V> m, String k) {
        if (m.containsKey(k)) {
            return m.get(k);
        }
        throw new Error();
    }

    static <V extends @Nullable CharSequence> V annotatedTypeVariable(
            Map<String, ? extends @Nullable V> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (return.type.incompatible)
            return m.get(k);
        }
        throw new Error();
    }

    interface Holder<V extends @Nullable Object> {
        @Pure
        Map<String, ? extends V> map();
    }

    static int method(Holder<@Nullable String> h, String k) {
        if (h.map().containsKey(k)) {
            // :: error: (dereference.of.nullable)
            return h.map().get(k).length();
        }
        return 0;
    }

    // The value type is the capture of a wildcard whose bound is a captured type variable.
    static int captureOfCapture(Holder<? extends @Nullable String> h, String k) {
        if (h.map().containsKey(k)) {
            // :: error: (dereference.of.nullable)
            return h.map().get(k).length();
        }
        return 0;
    }

    static int nonNullCaptureOfCapture(Holder<? extends String> h, String k) {
        if (h.map().containsKey(k)) {
            return h.map().get(k).length();
        }
        return 0;
    }
}
