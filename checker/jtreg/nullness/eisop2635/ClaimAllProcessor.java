import java.io.IOException;
import java.io.Writer;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;

/**
 * Claims all annotations of the first round, so that javac does not call a later processor in that
 * round, and generates a source file, so that there is another round, in which it claims nothing.
 * Lombok does all three.
 */
@SupportedAnnotationTypes("*")
public class ClaimAllProcessor extends AbstractProcessor {
    private boolean generated = false;

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (!generated) {
            generated = true;
            try (Writer w = processingEnv.getFiler().createSourceFile("Generated").openWriter()) {
                w.write("class Generated {}\n");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return !annotations.isEmpty();
    }
}
