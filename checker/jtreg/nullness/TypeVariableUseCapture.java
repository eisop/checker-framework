/*
 * @test
 * @summary Test that an error for a captured wildcard as the required type gets no note about type
 * variable uses. The test checks the diagnostics instead of comparing them to a reference file,
 * because the messages contain the ids of captured type variables, which depend on the other
 * compilations in the same VM.
 *
 * @compile TypeVariableUseCapture.java
 * @run main TypeVariableUseCapture
 */

import org.checkerframework.checker.nullness.NullnessChecker;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

public class TypeVariableUseCapture {
    public static void main(String[] args) throws Exception {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        StandardJavaFileManager fileManager = javac.getStandardFileManager(null, null, null);
        File input =
                new File(System.getProperty("test.src", "."), "TypeVariableUseCaptureInput.java");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        JavaCompiler.CompilationTask task =
                javac.getTask(
                        null,
                        fileManager,
                        diagnostics,
                        Arrays.asList("-proc:only"),
                        null,
                        fileManager.getJavaFileObjects(input));
        task.setProcessors(Arrays.asList(new NullnessChecker()));
        task.call();

        List<String> errors = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
            if (d.getKind() == Diagnostic.Kind.ERROR) {
                errors.add(d.getMessage(null));
            }
        }
        if (errors.isEmpty()) {
            throw new AssertionError("expected an argument.type.incompatible error, found none");
        }
        for (String error : errors) {
            if (!error.contains("argument.type.incompatible")) {
                throw new AssertionError("unexpected error: " + error);
            }
            if (error.contains("Note:")) {
                throw new AssertionError("unexpected note: " + error);
            }
        }
    }
}
