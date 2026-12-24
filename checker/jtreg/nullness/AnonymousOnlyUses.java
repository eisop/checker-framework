/*
 * @test
 * @summary Test that -AonlyUses and -AskipUses select an anonymous class creation by the class or
 * interface it extends or implements, and a member of an anonymous class by the name of that
 * anonymous class.
 *
 * @compile/fail/ref=AnonymousOnlyUses.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AonlyUses=Checked -Anomsgtext AnonymousOnlyUses.java
 * @compile/fail/ref=AnonymousSkipUses.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AskipUses=Checked -Anomsgtext AnonymousOnlyUses.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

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

    static class CheckedG<T extends @Nullable Object> {}

    static class OtherG<T extends @Nullable Object> {}

    interface CheckedI<T extends @Nullable Object> {}

    interface OtherI<T extends @Nullable Object> {}

    // The assignments are skipped like the creations.
    void assignments() {
        CheckedG<String> g1 = new CheckedG<@Nullable String>();
        CheckedG<String> g2 = new CheckedG<@Nullable String>() {};
        OtherG<String> g3 = new OtherG<@Nullable String>();
        OtherG<String> g4 = new OtherG<@Nullable String>() {};
        CheckedI<String> i1 = new CheckedI<@Nullable String>() {};
        OtherI<String> i2 = new OtherI<@Nullable String>() {};
    }

    enum CheckedE {
        A(null) {},
        B(null);

        CheckedE(String s) {}
    }

    enum OtherE {
        A(null) {},
        B(null);

        OtherE(String s) {}
    }

    // The enclosing class of the creation does not matter.
    static class CheckedUser {
        void m() {
            new OtherC(null);
            new OtherC(null) {};
        }
    }
}
