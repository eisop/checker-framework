/*
 * @test
 * @summary Test the note for an error between two uses of the same type variable in the Lock
 * Checker, whose qualifiers have arguments.
 *
 * @compile/fail/ref=TypeVariableUseMessage.out -XDrawDiagnostics -processor org.checkerframework.checker.lock.LockChecker TypeVariableUseMessage.java
 */

import org.checkerframework.checker.lock.qual.GuardedBy;

public class TypeVariableUseMessage {
    final Object lock = new Object();

    <T> T guarded(@GuardedBy("lock") T t) {
        return t;
    }
}
