package org.checkerframework.checker.test.junit;

import org.checkerframework.checker.calledmethods.CalledMethodsChecker;
import org.checkerframework.checker.lock.LockChecker;
import org.checkerframework.checker.nullness.NullnessChecker;
import org.checkerframework.checker.resourceleak.ResourceLeakChecker;
import org.checkerframework.checker.tainting.TaintingChecker;
import org.checkerframework.common.value.ValueChecker;
import org.checkerframework.framework.source.SourceChecker;
import org.junit.Assert;
import org.junit.Test;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.tools.Diagnostic;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.JavaFileObject.Kind;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Tests that the compiler reports an invalid value of an on/off option as one error, whenever and
 * wherever the option is read. {@code BooleanOptionTest} tests which values are valid.
 */
public class InvalidBooleanOptionTest {

    /** The program that most tests compile. */
    private static final String CODE = "class Test { void m(String s) { s.length(); } }";

    /** An option that a type factory reads. */
    @Test
    public void typeFactory() {
        assertInvalid(new TaintingChecker(), CODE, "assumePure");
    }

    /** Options that are read to determine the subcheckers, before an error can be reported. */
    @Test
    public void subcheckers() {
        assertInvalid(new NullnessChecker(), CODE, "assumeKeyFor");
        // These two determine the same subchecker. Each must be read even if the other decides.
        assertInvalid(new ResourceLeakChecker(), CODE, "disableReturnsReceiver");
        assertInvalid(new ResourceLeakChecker(), CODE, "enableReturnsReceiverForRlc");
    }

    /** Options without an effect, because another option or the checker implies them. */
    @Test
    public void implied() {
        assertInvalid(new TaintingChecker(), CODE, "printAllQualifiers", "-AprintVerboseGenerics");
        assertInvalid(new LockChecker(), CODE, "concurrentSemantics");
    }

    /** An option for the analysis of code, in a program without code. */
    @Test
    public void noCode() {
        assertInvalid(new ResourceLeakChecker(), "@interface Test {}", "permitInitializationLeak");
    }

    /** An option that is used for every method call and at the end is reported only once. */
    @Test
    public void reportedOnce() {
        assertInvalid(new CalledMethodsChecker(), CODE, "countFrameworkBuildCalls");
    }

    /** The Value Checker never resolves reflection. The error names the additional value. */
    @Test
    public void resolveReflection() {
        String message = assertInvalid(new ValueChecker(), CODE, "resolveReflection");
        Assert.assertTrue(message, message.contains("true, false, on, off, or debug"));
    }

    /** For javac, {@code -Aopt=} is an option without a value, which is valid. */
    @Test
    public void emptyValue() {
        Assert.assertEquals(
                Collections.emptyList(), compile(new TaintingChecker(), CODE, "-AassumePure="));
    }

    /**
     * Asserts that the invalid value "x" of an option is the only thing that is reported.
     *
     * @param checker the checker to run
     * @param source the program to compile
     * @param option the name of the option
     * @param otherOptions other options for the compiler
     * @return the error message
     */
    private static String assertInvalid(
            SourceChecker checker, String source, String option, String... otherOptions) {
        List<Diagnostic<?>> diagnostics =
                compile(checker, source, "-A" + option + "=x", otherOptions);
        Assert.assertEquals(diagnostics.toString(), 1, diagnostics.size());
        Assert.assertEquals(Diagnostic.Kind.ERROR, diagnostics.get(0).getKind());
        String message = diagnostics.get(0).getMessage(null);
        Assert.assertTrue(message, message.contains("-A" + option + " option"));
        return message;
    }

    /**
     * Compiles a program, and asserts that the compilation fails if and only if there are
     * diagnostics.
     *
     * @param checker the checker to run
     * @param source the program to compile
     * @param option an option for the compiler
     * @param otherOptions other options for the compiler
     * @return the diagnostics
     */
    private static List<Diagnostic<?>> compile(
            SourceChecker checker, String source, String option, String... otherOptions) {
        List<String> options = new ArrayList<>(Arrays.asList(otherOptions));
        Collections.addAll(options, option, "-proc:only", "-AnoJreVersionCheck");
        List<Diagnostic<?>> diagnostics = new ArrayList<>();
        JavaFileObject file =
                new SimpleJavaFileObject(URI.create("string:///Test.java"), Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return source;
                    }
                };
        JavaCompiler.CompilationTask task =
                ToolProvider.getSystemJavaCompiler()
                        .getTask(
                                null,
                                null,
                                diagnostics::add,
                                options,
                                null,
                                Collections.singletonList(file));
        task.setProcessors(Collections.singletonList(checker));
        boolean success = task.call();
        Assert.assertEquals(diagnostics.toString(), success, diagnostics.isEmpty());
        return diagnostics;
    }
}
