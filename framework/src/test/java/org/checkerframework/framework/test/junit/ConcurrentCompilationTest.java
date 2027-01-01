package org.checkerframework.framework.test.junit;

import org.checkerframework.common.value.ValueChecker;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.plumelib.util.StringsPlume;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Tests that several compilations in one JVM, as in a Gradle daemon or a language server, do not
 * interfere with each other and do not stay in memory: a checker must not keep the state of a
 * compilation in a static field.
 */
public class ConcurrentCompilationTest {

    /** The number of concurrent compilations. */
    private static final int THREADS = 4;

    /** The number of compilations of a file. */
    private static final int COMPILATIONS = 16;

    /** The directory for the source file. */
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /** Members of a class without errors. The two methods use different visitors. */
    private static final String NO_ERRORS =
            "  <T extends Comparable<T>> List<? super T> m%1$d(Map<T, List<T>> m, T t)"
                    + " { for (T k : m.keySet()) { m.get(k).add(t); }"
                    + " return new ArrayList<>(m.get(t)); }%n"
                    + "  <T extends Comparable<@UnknownVal T>> int n%1$d(T t, int i)"
                    + " { switch (i) { case 0: return t.compareTo(t); default: return i; } }%n";

    /** A member of a class, with an error whose message contains a found and a required type. */
    private static final String ERROR =
            "  void m%d(Map<String, Map<String, List<Integer>>> m)"
                    + " { Map<String, Map<String, List<@IntVal(1) Integer>>> n = m; }%n";

    /**
     * Runs a checker in several concurrent compilations of a file without errors.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test(timeout = 300_000)
    public void noErrors() throws Exception {
        File file = writeSource(NO_ERRORS, 50);
        Result expected = compile(file, new ValueChecker());
        Assert.assertEquals("", expected.output);
        Assert.assertTrue(expected.success);
        compileConcurrently(file, expected);
    }

    /**
     * Runs a checker in several concurrent compilations of a file with errors.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test(timeout = 300_000)
    public void errors() throws Exception {
        File file = writeSource(ERROR, 90);
        Result expected = compile(file, new ValueChecker());
        Assert.assertEquals(
                expected.output,
                90,
                StringsPlume.count(expected.output, "[assignment.type.incompatible]"));
        Assert.assertFalse(expected.success);
        compileConcurrently(file, expected);
    }

    /**
     * Tests that a finished compilation does not stay in memory: no static field leads to its type
     * factory.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test(timeout = 300_000)
    public void typeFactoryIsFreed() throws Exception {
        File file = writeSource(NO_ERRORS + ERROR.replace("m%d", "e%1$d"), 1);
        WeakReference<Object> typeFactory = typeFactoryOfCompilation(file);
        for (int i = 0; i < 100 && typeFactory.get() != null; i++) {
            System.gc();
            Thread.sleep(50);
        }
        Assert.assertNull("The type factory is still reachable.", typeFactory.get());
    }

    /**
     * Tests that each compilation reports the warnings about a stub file: the first one must not
     * suppress those of the next one.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test(timeout = 300_000)
    public void stubFileWarnings() throws Exception {
        File file = writeSource("", 1);
        File stubFile = folder.newFile("missing.astub");
        Files.write(
                stubFile.toPath(),
                "package java.lang; class MissingType {}".getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i < 2; i++) {
            Result result =
                    compile(file, new ValueChecker(), "-Werror", "-Astubs=" + stubFile.getPath());
            Assert.assertEquals(
                    result.output,
                    1,
                    StringsPlume.count(result.output, "type not found: java.lang.MissingType"));
            Assert.assertFalse(result.success);
        }
    }

    /**
     * Compiles a file with an error and returns the type factory of the checker.
     *
     * @param file the file to compile
     * @return the type factory that the compilation used
     * @throws Exception if the compilation cannot be run
     */
    private static WeakReference<Object> typeFactoryOfCompilation(File file) throws Exception {
        ValueChecker checker = new ValueChecker();
        Result result = compile(file, checker);
        Assert.assertTrue(result.output, result.output.contains("[assignment.type.incompatible]"));
        return new WeakReference<>(checker.getTypeFactory());
    }

    /**
     * Writes a class to a file.
     *
     * @param methods a format string for members of the class, whose argument is an integer
     * @param copies how often to write {@code methods}
     * @return the file
     * @throws IOException if the file cannot be written
     */
    private File writeSource(String methods, int copies) throws IOException {
        StringBuilder source =
                new StringBuilder(
                        "import java.util.*;\n"
                                + "import org.checkerframework.common.value.qual.*;\n"
                                + "class Test {\n");
        for (int i = 0; i < copies; i++) {
            source.append(String.format(methods, i));
        }
        source.append("}\n");
        File file = folder.newFile("Test.java");
        Files.write(file.toPath(), source.toString().getBytes(StandardCharsets.UTF_8));
        return file;
    }

    /**
     * Runs several concurrent compilations and checks that each has the expected result.
     *
     * @param file the file to compile
     * @param expected the expected result
     * @throws Exception if a compilation cannot be run
     */
    private static void compileConcurrently(File file, Result expected) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<Result>> results = new ArrayList<>();
            for (int i = 0; i < COMPILATIONS; i++) {
                results.add(executor.submit(() -> compile(file, new ValueChecker())));
            }
            for (Future<Result> future : results) {
                Result result = future.get();
                Assert.assertEquals(expected.output, result.output);
                Assert.assertEquals(expected.success, result.success);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    /** The result of a compilation. */
    private static class Result {

        /** Whether the compilation succeeded. */
        final boolean success;

        /** The output of the compiler; empty if there are no diagnostics. */
        final String output;

        /**
         * Creates a Result.
         *
         * @param success whether the compilation succeeded
         * @param output the output of the compiler
         */
        Result(boolean success, String output) {
            this.success = success;
            this.output = output;
        }
    }

    /**
     * Compiles a file.
     *
     * @param file the file to compile
     * @param checker the checker to run
     * @param options additional options for the compiler
     * @return the result of the compilation
     * @throws Exception if the compilation cannot be run
     */
    private static Result compile(File file, ValueChecker checker, String... options)
            throws Exception {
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
            boolean success = task.call();
            return new Result(success, out.toString());
        }
    }
}
