package org.checkerframework.framework.test.junit;

import org.checkerframework.framework.test.CheckerFrameworkPerDirectoryTest;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.util.List;

/**
 * Runs the tests of the Viewpoint Test Checker with {@code -AatfDoNotCache}, which must give the
 * same diagnostics as with caching.
 */
public class ViewpointTestCheckerDoNotCacheTest extends CheckerFrameworkPerDirectoryTest {

    /**
     * Creates a ViewpointTestCheckerDoNotCacheTest.
     *
     * @param testFiles the files containing test code, which will be type-checked
     */
    public ViewpointTestCheckerDoNotCacheTest(List<File> testFiles) {
        super(
                testFiles,
                viewpointtest.ViewpointTestChecker.class,
                "viewpointtest",
                "-AatfDoNotCache");
    }

    /**
     * Returns the directories containing test code.
     *
     * @return the directories containing test code
     */
    @Parameters
    public static String[] getTestDirs() {
        return new String[] {"viewpointtest"};
    }
}
