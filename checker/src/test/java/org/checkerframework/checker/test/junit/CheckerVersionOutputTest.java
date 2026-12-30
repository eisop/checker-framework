package org.checkerframework.checker.test.junit;

import org.checkerframework.checker.nullness.NullnessChecker;
import org.checkerframework.framework.source.SourceChecker;
import org.checkerframework.framework.source.SourceVisitor;
import org.checkerframework.javacutil.BugInCF;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.InputStream;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Tests that a checker prints the version in the git.properties file of this build, which is the
 * one in checker.jar. {@code CheckerVersionTest} tests the versions of other builds.
 */
public class CheckerVersionOutputTest {

    /** A checker that crashes when it starts. */
    public static class CrashingChecker extends SourceChecker {
        @Override
        protected SourceVisitor<?, ?> createSourceVisitor() {
            throw new BugInCF("deliberate crash");
        }
    }

    /** The directory for the source file. */
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /** The version that a checker is expected to print. */
    private String expectedVersion;

    /**
     * Computes the expected version.
     *
     * @throws Exception if git.properties cannot be read
     */
    @Before
    public void readVersion() throws Exception {
        Properties properties = new Properties();
        try (InputStream in = SourceChecker.class.getResourceAsStream("/git.properties")) {
            Assert.assertNotNull("no git.properties", in);
            properties.load(in);
        }
        String version = properties.getProperty("git.build.version");
        Assert.assertNotNull("no version in " + properties, version);
        boolean dirty = properties.getProperty("git.dirty").equals("true");
        // Only a snapshot names its branch, so that a release can be rebuilt from its tag.
        String branch = properties.getProperty("git.branch");
        Assert.assertEquals(properties.toString(), version.endsWith("-SNAPSHOT"), branch != null);
        expectedVersion = version;
        if (version.endsWith("-SNAPSHOT") || dirty) {
            if (branch != null && !branch.isEmpty() && !branch.equals("HEAD")) {
                expectedVersion += ", branch " + branch;
            }
            expectedVersion +=
                    ", "
                            + properties.getProperty("git.commit.time").substring(0, 10)
                            + ", commit "
                            + properties.getProperty("git.commit.id.abbrev")
                            + (dirty ? ", dirty=true" : "");
        }
    }

    /**
     * Tests {@code -Aversion}.
     *
     * @throws Exception if the compilation cannot be run
     */
    @Test
    public void versionOption() throws Exception {
        // A checker prints the version once per JVM.
        String output = compile(new NullnessChecker(), "-Aversion");
        Assert.assertEquals(
                "Note: Checker Framework " + expectedVersion + System.lineSeparator(), output);
    }

    /**
     * Tests the message about a crash, which users copy into bug reports.
     *
     * @throws Exception if the compilation cannot be run
     */
    @Test
    public void crash() throws Exception {
        String output = compile(new CrashingChecker());
        Assert.assertTrue(output, output.contains("deliberate crash"));
        Assert.assertTrue(
                output, output.contains("Version: Checker Framework " + expectedVersion + ". "));
    }

    /**
     * Compiles a class with a checker.
     *
     * @param checker the checker to run
     * @param options additional options for the compiler
     * @return the output of the compiler
     * @throws Exception if the compilation cannot be run
     */
    private String compile(SourceChecker checker, String... options) throws Exception {
        File file = folder.newFile("Test.java");
        Files.write(file.toPath(), "class Test {}".getBytes(StandardCharsets.UTF_8));
        List<String> allOptions = new ArrayList<>(Arrays.asList(options));
        Collections.addAll(allOptions, "-proc:only", "-AnoJreVersionCheck");
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Writer out = new StringWriter();
        try (StandardJavaFileManager fileManager =
                compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            JavaCompiler.CompilationTask task =
                    compiler.getTask(
                            out,
                            fileManager,
                            null,
                            allOptions,
                            null,
                            fileManager.getJavaFileObjects(file));
            task.setProcessors(Collections.singletonList(checker));
            task.call();
            return out.toString();
        }
    }
}
