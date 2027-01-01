package org.checkerframework.framework.testutil;

import com.sun.source.util.JavacTask;

import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.IOException;
import java.io.StringWriter;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.annotation.processing.Processor;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.DiagnosticListener;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** Runs javac on source code in strings, for tests that need trees, elements, or types. */
public final class InMemoryJavac {

    /** Do not instantiate. */
    private InMemoryJavac() {
        throw new AssertionError("Class InMemoryJavac cannot be instantiated.");
    }

    /**
     * Returns a source file with the given content.
     *
     * @param className the binary name of a class in the file, which determines the file name
     * @param code the source code
     * @return a source file
     */
    public static JavaFileObject source(String className, String code) {
        return new SimpleJavaFileObject(
                URI.create("string:///" + className.replace('.', '/') + ".java"),
                JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return code;
            }
        };
    }

    /**
     * Creates a compilation task without annotation processing. To get trees, call {@link
     * JavacTask#parse}. To get elements and types, call {@link JavacTask#analyze}.
     *
     * @param className the binary name of a class in {@code code}
     * @param code the source code
     * @param options options for javac, in addition to {@code -proc:none}
     * @return a compilation task
     */
    public static JavacTask task(String className, String code, String... options) {
        List<String> allOptions = new ArrayList<>(Arrays.asList(options));
        allOptions.add("-proc:none");
        return task(null, allOptions, Collections.singletonList(source(className, code)));
    }

    /**
     * Creates a compilation task.
     *
     * @param diagnostics receives the diagnostics, or null to ignore them
     * @param options all options for javac
     * @param sources the source files
     * @return a compilation task
     */
    public static JavacTask task(
            @Nullable DiagnosticListener<? super JavaFileObject> diagnostics,
            List<String> options,
            List<JavaFileObject> sources) {
        // Do not cast the result of getTask directly: if it is declared to return a JavacTask, then
        // javac warns about a redundant cast.
        JavaCompiler.CompilationTask task =
                ToolProvider.getSystemJavaCompiler()
                        .getTask(new StringWriter(), null, diagnostics, options, null, sources);
        return (JavacTask) task;
    }

    /**
     * Compiles a source file without annotation processing, and returns the element of a class that
     * it declares. The source file can have errors: javac creates an element for a declaration that
     * mentions an unknown type, and the kind of that type is {@link
     * javax.lang.model.type.TypeKind#ERROR}.
     *
     * @param className the fully-qualified name of the top-level class to return
     * @param code the source code
     * @return the element of the class {@code className}
     * @throws IOException if javac cannot analyze the source file
     */
    public static TypeElement typeElement(String className, String code) throws IOException {
        JavacTask task = task(className, code);
        task.analyze();
        TypeElement result = task.getElements().getTypeElement(className);
        if (result == null) {
            throw new AssertionError("no class " + className + " in: " + code);
        }
        return result;
    }

    /**
     * Runs a checker on a source file, which must not have an error. Afterwards, the type factory
     * of the checker can create types.
     *
     * @param checker a checker
     * @param className the binary name of a class in {@code code}
     * @param code the source code
     * @param options options for javac, in addition to the class path
     * @return the compilation task, which has been analyzed
     * @throws IOException if javac cannot analyze the source file
     */
    public static JavacTask runChecker(
            Processor checker, String className, String code, String... options)
            throws IOException {
        List<String> allOptions = new ArrayList<>(Arrays.asList(options));
        Collections.addAll(
                allOptions,
                "-classpath",
                System.getProperty("java.class.path"),
                "-AnoJreVersionCheck");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        JavacTask task =
                task(diagnostics, allOptions, Collections.singletonList(source(className, code)));
        task.setProcessors(Collections.singletonList(checker));
        task.analyze();
        for (Diagnostic<?> diagnostic : diagnostics.getDiagnostics()) {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                throw new AssertionError("unexpected error: " + diagnostic.getMessage(null));
            }
        }
        return task;
    }
}
