package org.checkerframework.framework.test.junit;

import org.checkerframework.framework.test.CheckerFrameworkPerFileTest;
import org.checkerframework.framework.test.TestUtilities;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/**
 * Runs the tests of the Viewpoint Test Checker with {@code -AatfDoNotCache}, which must give the
 * same diagnostics as with caching.
 */
public class ViewpointTestCheckerDoNotCacheTest extends CheckerFrameworkPerFileTest {

    /**
     * The tests for which the Viewpoint Test Checker crashes or gives other diagnostics without
     * caching.
     */
    private static final List<String> DIFFERENT_WITHOUT_CACHING =
            Arrays.asList("Issue386.java", "RawFBoundedAdaptation.java", "VarargsConstructor.java");

    /**
     * Creates a ViewpointTestCheckerDoNotCacheTest.
     *
     * @param testFile the file containing test code, which will be type-checked
     */
    public ViewpointTestCheckerDoNotCacheTest(File testFile) {
        super(
                testFile,
                viewpointtest.ViewpointTestChecker.class,
                "viewpointtest",
                "-AatfDoNotCache");
    }

    /**
     * Returns the files containing test code.
     *
     * @return the files containing test code
     */
    @Parameters
    public static List<File> getTestFiles() {
        List<File> testFiles = TestUtilities.findNestedJavaTestFiles("viewpointtest");
        testFiles.removeIf(file -> DIFFERENT_WITHOUT_CACHING.contains(file.getName()));
        return testFiles;
    }
}
