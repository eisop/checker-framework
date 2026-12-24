package org.checkerframework.framework.test.junit;

import org.checkerframework.common.value.ValueChecker;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.StringWriter;
import java.io.Writer;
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
 * Tests that concurrent compilations in one JVM, as in a Gradle daemon or a language server, do not
 * interfere with each other: a checker must not keep the state of a compilation in a static field.
 */
public class ConcurrentCompilationTest {

    /** The number of concurrent compilations. */
    private static final int THREADS = 4;

    /** The number of compilations. */
    private static final int COMPILATIONS = 16;

    /** The directory for the source and class files. */
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /**
     * Runs a checker in several concurrent compilations, which must all succeed.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test
    public void concurrentCompilations() throws Exception {
        StringBuilder source = new StringBuilder("import java.util.*;\nclass Test {\n");
        for (int i = 0; i < 50; i++) {
            source.append(
                    String.format(
                            "  <T extends Comparable<T>> List<? super T> m%d(Map<T, List<T>> m, T t)"
                                    + " { for (T k : m.keySet()) { m.get(k).add(t); }"
                                    + " return new ArrayList<>(m.get(t)); }%n",
                            i));
        }
        source.append("}\n");
        File file = folder.newFile("Test.java");
        Files.write(file.toPath(), source.toString().getBytes(StandardCharsets.UTF_8));

        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < COMPILATIONS; i++) {
                File output = folder.newFolder();
                results.add(executor.submit(() -> compile(file, output)));
            }
            for (Future<String> result : results) {
                Assert.assertEquals("", result.get());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Compiles a file with the Value Checker.
     *
     * @param file the file to compile
     * @param output the directory for class files
     * @return the output of the compiler; empty if there are no diagnostics
     * @throws Exception if the compilation cannot be run
     */
    private static String compile(File file, File output) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Writer out = new StringWriter();
        try (StandardJavaFileManager fileManager =
                compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            JavaCompiler.CompilationTask task =
                    compiler.getTask(
                            out,
                            fileManager,
                            null,
                            Arrays.asList("-proc:only", "-d", output.getPath()),
                            null,
                            fileManager.getJavaFileObjects(file));
            task.setProcessors(Collections.singletonList(new ValueChecker()));
            boolean success = task.call();
            return success ? out.toString() : "Compilation failed: " + out;
        }
    }
}
