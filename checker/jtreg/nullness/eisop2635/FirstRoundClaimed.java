/*
 * @test
 * @summary A checker processes the classes and packages of the first round of annotation
 * processing when an earlier processor claims all of its annotations, but not a class found on the
 * source path. A processor that supports only some annotations still sees only the rounds in which
 * javac calls it. jtreg puts this directory on the source path, so javac finds Implicit.java there.
 *
 * @compile ClaimAllProcessor.java RecordingProcessor.java SelectiveProcessor.java DeprecatedGenerator.java
 * @compile/fail/ref=FirstRoundClaimed.out -XDrawDiagnostics -processor ClaimAllProcessor,org.checkerframework.checker.nullness.NullnessChecker FirstRoundClaimed.java Plain.java
 * @compile/ref=Claimed.out -XDrawDiagnostics -processor ClaimAllProcessor,RecordingProcessor FirstRoundClaimed.java Plain.java pkg/package-info.java
 * @compile/ref=Ordinary.out -XDrawDiagnostics -processor RecordingProcessor FirstRoundClaimed.java Plain.java pkg/package-info.java
 * @compile/ref=Selective.out -XDrawDiagnostics -processor DeprecatedGenerator,SelectiveProcessor Plain.java
 */
@Deprecated
public class FirstRoundClaimed {
    Implicit implicit = new Implicit();

    void test() {
        Object x = null;
        x.toString();
    }
}

class Second {
    void test() {
        Object x = null;
        x.toString();
    }
}
