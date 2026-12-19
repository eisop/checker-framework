/*
 * @test
 * @summary The checker checks the classes of the first round of annotation processing when an
 * earlier processor claims all of its annotations.
 *
 * @compile ClaimAllProcessor.java
 * @compile/fail/ref=FirstRoundClaimed.out -XDrawDiagnostics -processor ClaimAllProcessor,org.checkerframework.checker.nullness.NullnessChecker FirstRoundClaimed.java
 */
@Deprecated
public class FirstRoundClaimed {
    void test() {
        Object x = null;
        x.toString();
    }
}
