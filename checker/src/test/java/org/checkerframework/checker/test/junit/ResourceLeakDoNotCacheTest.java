package org.checkerframework.checker.test.junit;

import org.checkerframework.checker.resourceleak.ResourceLeakChecker;
import org.checkerframework.framework.test.CheckerFrameworkPerDirectoryTest;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.util.List;

/**
 * Tests for the Resource Leak Checker with the type caches of the type factory turned off ({@code
 * -AatfDoNotCache}). The option must not change any diagnostic, so this uses the directory of
 * {@link ResourceLeakTest}. The Resource Leak Checker looks up the results of its subcheckers by
 * the blocks of its own control flow graph, so all of them must use the same graph.
 */
public class ResourceLeakDoNotCacheTest extends CheckerFrameworkPerDirectoryTest {

    /**
     * Creates a ResourceLeakDoNotCacheTest.
     *
     * @param testFiles the files containing test code, which will be type-checked
     */
    public ResourceLeakDoNotCacheTest(List<File> testFiles) {
        super(
                testFiles,
                ResourceLeakChecker.class,
                "resourceleak",
                "-AatfDoNotCache",
                "-AwarnUnneededSuppressions",
                "-encoding",
                "UTF-8");
    }

    /**
     * Returns the directories containing test code.
     *
     * @return the directories containing test code
     */
    @Parameters
    public static String[] getTestDirs() {
        return new String[] {"resourceleak"};
    }
}
