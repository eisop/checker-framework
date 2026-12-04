/*
 * @test
 * @summary Test that the superclass of a class from a class file that extends an inner class of a
 * generic superclass has the type arguments of that superclass.
 *
 * @compile -proc:none Lib.java
 * @compile/fail/ref=InnerClassFile.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker InnerClassFile.java
 */

public class InnerClassFile {
    void use(Sub.C c, Sub.SN sn) {
        c.get().length();
        sn.get().length();
    }
}
