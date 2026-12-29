// After `!q.isEmpty()`, `q.peek()` is non-null until the queue may have been replaced, also through
// another expression.

import org.checkerframework.dataflow.qual.Pure;

import java.util.ArrayDeque;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

class NonEmptyQueueAliases<T> {
    static Queue<String> staticQueue = new ArrayDeque<>();
    static Queue<String> otherQueue = new ArrayDeque<>();
    Queue<String> queue;
    NonEmptyQueueAliases<T> next;

    NonEmptyQueueAliases(Queue<String> queue, NonEmptyQueueAliases<T> next) {
        this.queue = queue;
        this.next = next;
    }

    static class Sub extends NonEmptyQueueAliases<String> {
        Sub(Queue<String> queue, Sub next) {
            super(queue, next);
        }
    }

    static void staticField(Queue<String> newQueue) {
        if (!staticQueue.isEmpty()) {
            Sub.staticQueue = newQueue;
            // :: error: (dereference.of.nullable)
            staticQueue.peek().toString();
        }
    }

    static void instanceField(Sub a, Sub b, Queue<String> newQueue) {
        if (!a.queue.isEmpty()) {
            b.queue = newQueue;
            // :: error: (dereference.of.nullable)
            a.queue.peek().toString();
        }
    }

    static void receiver(Sub a, Sub b, Sub newNext) {
        if (!a.next.queue.isEmpty()) {
            b.next = newNext;
            // :: error: (dereference.of.nullable)
            a.next.queue.peek().toString();
        }
    }

    static void arrayElement(Queue<String>[] a, Queue<String>[] b, Queue<String> newQueue) {
        if (!a[0].isEmpty()) {
            b[0] = newQueue;
            // :: error: (dereference.of.nullable)
            a[0].peek().toString();
        }
    }

    @Pure
    Queue<String> getQueue() {
        return queue;
    }

    void getter(Queue<String> newQueue) {
        if (!getQueue().isEmpty()) {
            this.queue = newQueue;
            // :: error: (dereference.of.nullable)
            getQueue().peek().toString();
        }
    }

    // A pure method can depend on array contents, even for an array of primitives.
    @Pure
    Queue<String> select(int[] index) {
        return index[0] == 0 ? queue : next.queue;
    }

    void getterAfterArrayWrite(int[] index) {
        if (!select(index).isEmpty()) {
            index[0] = 1;
            // :: error: (dereference.of.nullable)
            select(index).poll().toString();
        }
    }

    static class Both extends LinkedList<String> {}

    // The two arrays can be the same array of type Both[].
    static void unrelatedArrayTypes(Queue<String>[] a, List<String>[] b, Both empty) {
        if (!a[0].isEmpty()) {
            b[0] = empty;
            // :: error: (dereference.of.nullable)
            a[0].peek().toString();
        }
    }

    static <A extends Queue<String>, B extends Queue<String>> void typeVariables(
            A[] a, B[] b, B empty) {
        if (!a[0].isEmpty()) {
            b[0] = empty;
            // :: error: (dereference.of.nullable)
            a[0].peek().toString();
        }
    }

    static void multidimensional(Queue<String>[][] a, List<String>[][] b, Both[] empty) {
        if (!a[0][0].isEmpty()) {
            b[0] = empty;
            // :: error: (dereference.of.nullable)
            a[0][0].peek().toString();
        }
    }

    static void indexInArray(Queue<String>[] a, int[] i, int[] j, long[] k) {
        if (!a[i[0]].isEmpty()) {
            k[0] = 1;
            a[i[0]].peek().toString();
            j[0] = 1;
            // :: error: (dereference.of.nullable)
            a[i[0]].peek().toString();
        }
    }

    static void otherArray(Queue<String>[] a, int[] seen) {
        if (!a[0].isEmpty()) {
            seen[0] = 1;
            a[0].peek().toString();
        }
    }

    // None of these assignments can replace the queue.
    static void notReplaced(Sub a, Queue<String> q, Queue<String>[] array, Queue<String> newQueue) {
        if (!q.isEmpty()) {
            a.queue = newQueue;
            staticQueue = newQueue;
            array[0] = newQueue;
            q.peek().toString();
        }
        if (!staticQueue.isEmpty()) {
            otherQueue = newQueue;
            a.queue = newQueue;
            q = newQueue;
            staticQueue.peek().toString();
        }
    }
}
