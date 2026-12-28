// The elements of type E are unboxed.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue3183 {
    static <E extends @Nullable Integer> void array(E[] es) {
        // :: error: (unboxing.of.nullable)
        for (int i : es) {
            int x = i / 4;
        }
    }

    static <E extends Integer> void list(List<@Nullable E> es) {
        // :: error: (unboxing.of.nullable)
        for (long l : es) {
            long x = l / 4;
        }
    }

    static <E extends Integer> void nonNull(E[] es) {
        for (int i : es) {
            int x = i / 4;
        }
    }
}
