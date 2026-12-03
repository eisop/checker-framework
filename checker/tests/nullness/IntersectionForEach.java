import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;
import java.util.List;
import java.util.RandomAccess;

public class IntersectionForEach {
    <T extends RandomAccess & List<@Nullable String>> void nullableElements(T t) {
        for (String s : t) {
            // :: error: (dereference.of.nullable)
            s.length();
        }
    }

    <T extends Serializable & Iterable<String>> void nonNullElements(T t) {
        for (String s : t) {
            s.length();
        }
    }
}
