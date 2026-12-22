package org.checkerframework.checker.test.junit;

import com.google.common.collect.ImmutableList;

import org.checkerframework.checker.signature.qual.BinaryName;
import org.checkerframework.framework.test.CheckerFrameworkPerDirectoryTest;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Runs Lombok and the Nullness Checker in the same invocation of javac, without delombok, and
 * checks that the Nullness Checker reports the expected errors in code that Lombok changes. Lombok
 * claims all annotations of the first round, so javac first calls the checker in the second round.
 */
public class NullnessNoDelombokTest extends CheckerFrameworkPerDirectoryTest {

    /** The annotation processors to run: Lombok, then the checker. */
    private static final ImmutableList<@BinaryName String> ANNOTATION_PROCS =
            ImmutableList.of(
                    "lombok.launch.AnnotationProcessorHider$AnnotationProcessor",
                    "lombok.launch.AnnotationProcessorHider$ClaimingProcessor",
                    org.checkerframework.checker.nullness.NullnessChecker.class.getName());

    /**
     * Create a NullnessNoDelombokTest.
     *
     * @param testFiles the files containing test code, which will be type-checked
     */
    public NullnessNoDelombokTest(List<File> testFiles) {
        super(
                testFiles,
                ANNOTATION_PROCS,
                "nullness-nodelombok",
                Collections.emptyList(),
                "-nowarn");
    }

    @Parameters
    public static String[] getTestDirs() {
        return new String[] {"nullness-nodelombok"};
    }

    /**
     * Removes {@code -AajavaChecks}: Lombok adds members to the classes it changes, so their trees
     * do not correspond to the source code that the ajava checks compare them with.
     *
     * @param previousOptions the options specified in the constructor
     * @return {@code previousOptions} without {@code -AajavaChecks}
     */
    @Override
    public List<String> customizeOptions(List<String> previousOptions) {
        List<String> options = new ArrayList<>(previousOptions);
        options.remove("-AajavaChecks");
        return options;
    }
}
