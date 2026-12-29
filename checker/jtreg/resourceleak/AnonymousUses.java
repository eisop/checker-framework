/*
 * @test
 * @summary Test that -AonlyUses and -AskipUses select the creation of an anonymous class by the
 * class it extends also in the Resource Leak Checker, which does not use BaseTypeVisitor to decide.
 *
 * @compile/fail/ref=AnonymousOnlyUses.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AonlyUses=Checked -Anomsgtext AnonymousUses.java
 * @compile/fail/ref=AnonymousSkipUses.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AskipUses=Checked -Anomsgtext AnonymousUses.java
 */

import org.checkerframework.checker.mustcall.qual.InheritableMustCall;

public class AnonymousUses {
    @InheritableMustCall("close")
    static class CheckedR {
        void close() {}
    }

    @InheritableMustCall("close")
    static class OtherR {
        void close() {}
    }

    void m() {
        new CheckedR();
        new CheckedR() {};
        new OtherR();
        new OtherR() {};
    }
}
