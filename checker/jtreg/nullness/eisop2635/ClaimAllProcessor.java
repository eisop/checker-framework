import java.io.IOException;
import java.io.Writer;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;

/**
 * In the first round, claims all annotations, so that javac does not call a later processor in that
 * round, and generates a source file with a nullness error, so that there is a second round. Claims
 * nothing in later rounds. Lombok does the same in the first round.
 */
@SupportedAnnotationTypes("*")
public class ClaimAllProcessor extends AbstractProcessor {
    /** Whether {@link #process} has been called. */
    private boolean called = false;

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (called) {
            return false;
        }
        called = true;
        try (Writer w = processingEnv.getFiler().createSourceFile("Generated").openWriter()) {
            w.write("class Generated {\n");
            w.write("    void test() {\n");
            w.write("        Object x = null;\n");
            w.write("        x.toString();\n");
            w.write("    }\n");
            w.write("}\n");
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return !annotations.isEmpty();
    }
}
