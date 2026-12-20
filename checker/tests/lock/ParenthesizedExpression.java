// Parentheses around a lock expression do not prevent it from matching.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.Holding;

public class ParenthesizedExpression {
    final Object lock = new Object();

    @GuardedBy("lock") Object g = new Object();

    @Holding("#1")
    static void needs(Object l) {}

    static void guarded(Object l, @GuardedBy("#1") Object o) {}

    void sync() {
        synchronized (lock) {
            needs((lock));
        }
    }

    void argument() {
        guarded((lock), g);
    }
}
