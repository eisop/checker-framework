package org.checkerframework.checker.test.junit;

import org.checkerframework.checker.units.UnitsChecker;
import org.checkerframework.checker.units.qual.Prefix;
import org.checkerframework.checker.units.qual.UnitsMultiple;
import org.checkerframework.checker.units.qual.UnknownUnits;
import org.checkerframework.framework.qual.SubtypeOf;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.plumelib.util.StringsPlume;

import java.io.File;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Tests that an external unit that one compilation loads with {@code -Aunits} is not a unit in the
 * next compilation in the same JVM, as in a Gradle daemon.
 */
public class UnitsCompilationIsolationTest {

    /** An external unit. */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE_USE)
    @SubtypeOf(UnknownUnits.class)
    public @interface Hz {
        /** The prefix. */
        Prefix value() default Prefix.one;
    }

    /** An alias of {@code @Hz(Prefix.kilo)}. */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE_USE)
    @SubtypeOf(UnknownUnits.class)
    @UnitsMultiple(quantity = Hz.class, prefix = Prefix.kilo)
    public @interface kHz {}

    /** The directory for the source file. */
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /**
     * Compiles the same file without, with, and again without external units.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test
    public void externalUnitsAreNotKept() throws Exception {
        String className = UnitsCompilationIsolationTest.class.getName();
        File file = folder.newFile("Test.java");
        // Three errors if Hz and kHz are units: a literal has no unit, and Hz differs from kHz.
        String source =
                "import "
                        + className
                        + ".*;\n"
                        + "class Test {\n"
                        + "  @Hz int hz = 1;\n"
                        + "  @kHz int khz = 1;\n"
                        + "  void m(@Hz int h) { khz = h; }\n"
                        + "}\n";
        Files.write(file.toPath(), source.getBytes(StandardCharsets.UTF_8));

        Assert.assertEquals("", compile(file));
        String output = compile(file, "-Aunits=" + className + "$Hz," + className + "$kHz");
        Assert.assertEquals(
                output, 3, StringsPlume.count(output, "[assignment.type.incompatible]"));
        Assert.assertEquals("", compile(file));
    }

    /**
     * Compiles a file with the Units Checker.
     *
     * @param file the file to compile
     * @param options additional options for the compiler
     * @return the output of the compiler; empty if there are no diagnostics
     * @throws Exception if the compilation cannot be run
     */
    private static String compile(File file, String... options) throws Exception {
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
            task.setProcessors(Collections.singletonList(new UnitsChecker()));
            task.call();
            return out.toString();
        }
    }
}
