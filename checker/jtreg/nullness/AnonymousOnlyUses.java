/*
 * @test
 * @summary Test that -AonlyUses selects an anonymous class creation by the class it extends, and
 * a member of an anonymous class by the name of that anonymous class.
 *
 * @compile/fail/ref=AnonymousOnlyUses.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AonlyUses=Checked -Anomsgtext AnonymousOnlyUses.java
 */

public class AnonymousOnlyUses {
    static class CheckedC {
        CheckedC(String o) {}
    }

    static class OtherC {
        OtherC(String o) {}
    }

    void anonymous() {
        new OtherC(null);
        new OtherC(null) {};
        new CheckedC(null);
        new CheckedC(null) {};
    }

    // A member of an anonymous class is selected by the name of the anonymous class, which
    // contains the name of the enclosing class.
    static class OtherOuter {
        Object o =
                new Object() {
                    void m(String s) {}

                    void n() {
                        m(null);
                    }
                };
    }

    static class CheckedOuter {
        Object o =
                new Object() {
                    void m(String s) {}

                    void n() {
                        m(null);
                    }
                };
    }
}
