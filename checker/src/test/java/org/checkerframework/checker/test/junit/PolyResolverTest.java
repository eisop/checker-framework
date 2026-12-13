package org.checkerframework.checker.test.junit;

import org.checkerframework.checker.testchecker.polyresolver.PolyResolverChecker;
import org.checkerframework.framework.test.CheckerFrameworkPerDirectoryTest;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.util.List;

/** Tests that an override of the two-argument resolve of qualifier polymorphism still runs. */
public class PolyResolverTest extends CheckerFrameworkPerDirectoryTest {

    /**
     * Create a PolyResolverTest.
     *
     * @param testFiles the files containing test code, which will be type-checked
     */
    public PolyResolverTest(List<File> testFiles) {
        super(testFiles, PolyResolverChecker.class, "polyresolver");
    }

    /**
     * Returns the directories of the test files.
     *
     * @return the directories of the test files
     */
    @Parameters
    public static String[] getTestDirs() {
        return new String[] {"polyresolver"};
    }
}
