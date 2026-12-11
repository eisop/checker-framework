package org.checkerframework.framework.test.test.junit;

import org.checkerframework.framework.test.TestUtilities;
import org.checkerframework.javacutil.SystemUtil;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Tests that {@link TestUtilities#isJavaTestFile} skips a test file according to its
 * {@code @below-javaN-jdk-skip-test} and {@code @above-javaN-jdk-skip-test} markers. The versions
 * are relative to the running JDK, so the tests hold on every JDK.
 */
public class JdkSkipMarkerTest {

    /** The version of the running JDK, as the test harness determines it. */
    private static final int V = SystemUtil.jreVersion;

    /** The directory that holds the test files. */
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    /** The number of test files written so far, which makes their names unique. */
    private int fileCount = 0;

    /**
     * Returns the marker that skips a test file when the JDK version is below the given version.
     *
     * @param n a JDK version
     * @return the marker {@code @below-javaN-jdk-skip-test}
     */
    private static String below(int n) {
        return "@below-java" + n + "-jdk-skip-test";
    }

    /**
     * Returns the marker that skips a test file when the JDK version is above the given version.
     *
     * @param n a JDK version
     * @return the marker {@code @above-javaN-jdk-skip-test}
     */
    private static String above(int n) {
        return "@above-java" + n + "-jdk-skip-test";
    }

    /**
     * Writes a Java file whose first line is a comment with the given text.
     *
     * @param comment the text of the comment
     * @return the file
     * @throws IOException if the file cannot be written
     */
    private File javaFile(String comment) throws IOException {
        File java = tmp.newFile("Test" + fileCount++ + ".java");
        Files.write(
                java.toPath(),
                Arrays.asList("// " + comment, "class Test {}"),
                StandardCharsets.UTF_8);
        return java;
    }

    /**
     * Asserts that a Java file with a comment with the given text runs.
     *
     * @param comment the text of the comment
     * @throws IOException if the file cannot be written
     */
    private void assertRuns(String comment) throws IOException {
        Assert.assertTrue(
                "should run on JDK " + V + ": " + comment,
                TestUtilities.isJavaTestFile(javaFile(comment)));
    }

    /**
     * Asserts that a Java file with a comment with the given text is skipped.
     *
     * @param comment the text of the comment
     * @throws IOException if the file cannot be written
     */
    private void assertSkipped(String comment) throws IOException {
        Assert.assertFalse(
                "should be skipped on JDK " + V + ": " + comment,
                TestUtilities.isJavaTestFile(javaFile(comment)));
    }

    /**
     * Tests that a below marker skips only when the JDK version is strictly lower.
     *
     * @throws IOException if a file cannot be written
     */
    @Test
    public void below() throws IOException {
        assertRuns(below(V - 1));
        assertRuns(below(V));
        assertSkipped(below(V + 1));
    }

    /**
     * Tests that an above marker skips only when the JDK version is strictly higher.
     *
     * @throws IOException if a file cannot be written
     */
    @Test
    public void above() throws IOException {
        assertSkipped(above(V - 1));
        assertRuns(above(V));
        assertRuns(above(V + 1));
    }

    /**
     * The versions for which the test harness used to recognize a below marker; it ignored the
     * marker for any other version.
     */
    private static final List<Integer> FORMER_BELOW_VERSIONS =
            Arrays.asList(9, 10, 11, 14, 16, 17, 18, 21, 22, 25);

    /**
     * Tests a below marker for a version above the running JDK that the test harness did not use to
     * recognize.
     *
     * @throws IOException if a file cannot be written
     */
    @Test
    public void belowUnlistedVersion() throws IOException {
        int n = V + 1;
        while (FORMER_BELOW_VERSIONS.contains(n)) {
            n++;
        }
        assertSkipped(below(n));
    }

    /**
     * Tests that every marker on a line counts, not just the first.
     *
     * @throws IOException if a file cannot be written
     */
    @Test
    public void severalMarkersOnOneLine() throws IOException {
        assertSkipped(below(V) + " " + above(V - 1));
        assertSkipped(above(V) + " " + below(V + 1));
        assertRuns(below(V) + " " + above(V));
    }

    /**
     * Tests files without a version marker.
     *
     * @throws IOException if a file cannot be written
     */
    @Test
    public void controls() throws IOException {
        assertRuns("no marker");
        assertRuns("@below-javaX-jdk-skip-test");
    }

    /**
     * Tests that the files of a directory are selected according to their markers.
     *
     * @throws IOException if a file cannot be written
     */
    @Test
    public void selectFilesOfDirectory() throws IOException {
        File runs = javaFile(below(V) + " " + above(V));
        javaFile(below(V + 1));
        javaFile(above(V - 1));
        Assert.assertEquals(
                Collections.singletonList(runs),
                TestUtilities.getJavaFilesAsArgumentList(tmp.getRoot()));
    }
}
