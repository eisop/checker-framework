package org.checkerframework.checker.test.junit;

import org.checkerframework.checker.testchecker.lubglb.FenumLubGlbChecker;
import org.checkerframework.framework.test.CheckerFrameworkPerDirectoryTest;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.util.List;

/** Runs the {@link FenumLubGlbChecker}. */
public class FenumLubGlbCheckerTest extends CheckerFrameworkPerDirectoryTest {

    /**
     * Create a FenumLubGlbCheckerTest.
     *
     * @param testFiles the files containing test code, which will be type-checked
     */
    public FenumLubGlbCheckerTest(List<File> testFiles) {
        super(testFiles, FenumLubGlbChecker.class, "");
    }

    /**
     * Returns the test directories.
     *
     * @return the test directories
     */
    @Parameters
    public static String[] getTestDirs() {
        return new String[] {"fenum-lubglb"};
    }
}
