/*
 * @test
 * @summary A default of a parent package makes the Initialization Checker's analysis necessary.
 *
 * @compile/fail/ref=SubpackageDefault.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker pkg/package-info.java SubpackageDefault.java
 */

package pkg.sub;

class SubpackageDefault {
    static class MyException extends RuntimeException {
        Object f = "";
    }

    void m() {
        try {
            throw new MyException();
        } catch (MyException e) {
            e.f.toString();
        }
    }
}
