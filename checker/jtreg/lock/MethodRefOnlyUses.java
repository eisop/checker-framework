/*
 * @test
 * @summary Test that the precondition of the method that a method reference refers to is reported
 * if -AonlyUses selects the class of that method, although it does not select the functional
 * interface.
 *
 * @compile/fail/ref=MethodRefOnlyUses.out -XDrawDiagnostics -processor org.checkerframework.checker.lock.LockChecker -AonlyUses=MethodRefOnlyUses -Anomsgtext MethodRefOnlyUses.java
 */

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.Holding;

import java.util.function.Supplier;

public class MethodRefOnlyUses {
    final Object lock = new Object();

    @GuardedBy("lock") Object guarded = new Object();

    @Holding("lock")
    int held() {
        return guarded.hashCode();
    }

    void test() {
        Supplier<Integer> ref = this::held;
        Supplier<Integer> lambda = () -> held();
    }
}
