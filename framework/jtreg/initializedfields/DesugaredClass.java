/*
 * @test
 * @summary Test the Initialized Fields Checker on a class that instantiates another class of the
 * same compilation, which javac has already desugared.
 *
 * @compile -processor org.checkerframework.common.initializedfields.InitializedFieldsChecker DesugaredClass.java Client.java
 */

public class DesugaredClass {
    int n;
    String s = "";

    DesugaredClass(int k) {
        n = k;
    }
}
