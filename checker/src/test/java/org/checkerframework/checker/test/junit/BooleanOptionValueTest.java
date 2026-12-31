package org.checkerframework.checker.test.junit;

import org.checkerframework.checker.calledmethods.CalledMethodsChecker;
import org.checkerframework.checker.lock.LockChecker;
import org.checkerframework.checker.nullness.NullnessChecker;
import org.checkerframework.checker.resourceleak.ResourceLeakChecker;
import org.checkerframework.checker.tainting.TaintingChecker;
import org.checkerframework.checker.units.UnitsChecker;
import org.checkerframework.common.value.ValueChecker;
import org.checkerframework.framework.source.SourceChecker;
import org.junit.Assert;
import org.junit.Before;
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
import java.util.function.Supplier;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Tests that an on/off option accepts only the values true, on, false, and off, and that an invalid
 * value is reported exactly once. The jtreg tests {@code ResolveReflectionValue}, {@code
 * ReturnsReceiverValue}, {@code ConservativeArgumentNullness}, and {@code
 * nullness/mode/ModeEnablesAssumePure} test that the values turn an option on and off.
 */
public class BooleanOptionValueTest {

    /** The valid values of most on/off options, for the error message. */
    private static final String VALID_VALUES = "true, false, on, or off";

    /** The directory for the source files. */
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /** A file with a class. */
    private File classFile;

    /** A file without any code to analyze. */
    private File noCodeFile;

    /**
     * Creates the source files.
     *
     * @throws Exception if a file cannot be written
     */
    @Before
    public void createFiles() throws Exception {
        classFile = createFile("Test.java", "class Test { void m(String s) { s.length(); } }");
        noCodeFile = createFile("NoCode.java", "@interface NoCode {}");
    }

    /**
     * Tests valid values. {@code -Aname=} is the same as {@code -Aname} for javac.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test
    public void validValues() throws Exception {
        for (String option : new String[] {"-AassumePure", "-AresolveReflection"}) {
            for (String value : new String[] {"", "=", "=true", "=on", "=false", "=off"}) {
                Assert.assertEquals(
                        option + value,
                        "",
                        compile(new TaintingChecker(), classFile, option + value));
            }
        }
        Assert.assertEquals(
                "", compile(new TaintingChecker(), classFile, "-AresolveReflection=debug"));
    }

    /**
     * Tests invalid values, for options that are read at different times: when the checker starts,
     * to determine the subcheckers, by a type factory, or when a message is printed.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test
    public void invalidValues() throws Exception {
        for (String value : new String[] {"flase", "TRUE", "1", "yes"}) {
            assertInvalid(TaintingChecker::new, "assumePure", value);
        }
        for (String option :
                new String[] {
                    "assumeAssertionsAreEnabled",
                    "noJreVersionCheck",
                    "nomsgtext",
                    "noPrintErrorStack",
                    "storeInBytecode",
                    "stubWarnIfNotFound",
                    "warns"
                }) {
            assertInvalid(TaintingChecker::new, option, "x");
        }
        assertInvalid(NullnessChecker::new, "assumeKeyFor", "x");
        assertInvalid(NullnessChecker::new, "assumeInitialized", "x", "-Amode=jspecify");
        assertInvalid(NullnessChecker::new, "conservativeArgumentNullnessAfterInvocation", "x");
    }

    /**
     * Tests that the error message for {@code -AresolveReflection} contains its additional value,
     * also for a checker that never resolves reflection.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test
    public void invalidResolveReflection() throws Exception {
        for (SourceChecker checker :
                new SourceChecker[] {new TaintingChecker(), new ValueChecker()}) {
            Assert.assertEquals(
                    expectedError("resolveReflection", "true, false, on, off, or debug", "x"),
                    compile(checker, classFile, "-AresolveReflection=x"));
        }
    }

    /**
     * Tests that an invalid value is reported if another option, or the checker, already decides
     * what the option decides.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test
    public void invalidValueWithOtherOption() throws Exception {
        assertInvalid(TaintingChecker::new, "printAllQualifiers", "x", "-AprintVerboseGenerics");
        assertInvalid(UnitsChecker::new, "printAllQualifiers", "x");
        assertInvalid(
                TaintingChecker::new,
                "assumePure",
                "x",
                "-AassumeSideEffectFree",
                "-AassumeDeterministic");
        assertInvalid(TaintingChecker::new, "assumeSideEffectFree", "x", "-AassumePure");
        assertInvalid(TaintingChecker::new, "assumeDeterministic", "x", "-AassumePure");
        assertInvalid(LockChecker::new, "concurrentSemantics", "x");
        assertInvalid(TaintingChecker::new, "binaryStubDiffCheck", "x", "-Aignorejdkastub");

        String enable = "enableReturnsReceiverForRlc";
        String disable = "disableReturnsReceiver";
        assertInvalid(ResourceLeakChecker::new, enable, "x");
        assertInvalid(ResourceLeakChecker::new, disable, "x");
        for (String value : new String[] {"=true", "=false"}) {
            assertInvalid(ResourceLeakChecker::new, enable, "x", "-A" + disable + value);
            assertInvalid(ResourceLeakChecker::new, disable, "x", "-A" + enable + value);
        }
    }

    /**
     * Tests that an invalid value is reported if there is no code to analyze, and only once if
     * there is.
     *
     * @throws Exception if a compilation cannot be run
     */
    @Test
    public void invalidValueWithoutCode() throws Exception {
        for (String option :
                new String[] {
                    "countFrameworkBuildCalls",
                    "countMustCall",
                    "noLightweightOwnership",
                    "permitInitializationLeak",
                    "permitStaticOwning"
                }) {
            assertInvalid(ResourceLeakChecker::new, option, "x");
        }
        assertInvalid(CalledMethodsChecker::new, "countFrameworkBuildCalls", "x");
    }

    /**
     * Asserts that an invalid value of an option is the only thing that is reported, for a file
     * with and for a file without code.
     *
     * @param checker creates the checker to run
     * @param option the name of the option
     * @param value the invalid value
     * @param otherOptions other options for the compiler
     * @throws Exception if a compilation cannot be run
     */
    private void assertInvalid(
            Supplier<SourceChecker> checker, String option, String value, String... otherOptions)
            throws Exception {
        List<String> options = new ArrayList<>(Arrays.asList(otherOptions));
        options.add("-A" + option + "=" + value);
        for (File file : new File[] {classFile, noCodeFile}) {
            Assert.assertEquals(
                    options + " " + file.getName(),
                    expectedError(option, VALID_VALUES, value),
                    compile(checker.get(), file, options.toArray(new String[0])));
        }
    }

    /**
     * Returns the output of the compiler for an invalid value of an option.
     *
     * @param option the name of the option
     * @param validValues the valid values
     * @param value the invalid value
     * @return the output of the compiler
     */
    private static String expectedError(String option, String validValues, String value) {
        return String.format(
                "error: The value of the -A%s option must be %s, but is \"%s\".%n1 error%n",
                option, validValues, value);
    }

    /**
     * Creates a file in {@link #folder}.
     *
     * @param name the name of the file
     * @param content the content of the file
     * @return the file
     * @throws Exception if the file cannot be written
     */
    private File createFile(String name, String content) throws Exception {
        File file = folder.newFile(name);
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    /**
     * Compiles a file with a checker.
     *
     * @param checker the checker to run
     * @param file the file to compile
     * @param options additional options for the compiler
     * @return the output of the compiler; empty if there are no diagnostics
     * @throws Exception if the compilation cannot be run
     */
    private static String compile(SourceChecker checker, File file, String... options)
            throws Exception {
        List<String> allOptions = new ArrayList<>();
        // The last one of two options with the same name counts.
        Collections.addAll(allOptions, "-proc:only", "-AnoJreVersionCheck");
        Collections.addAll(allOptions, options);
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
