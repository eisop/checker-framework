import java.io.IOException;
import java.io.Writer;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;

/** Generates a class annotated with {@code @Deprecated} in the first round and claims nothing. */
@SupportedAnnotationTypes("*")
public class DeprecatedGenerator extends AbstractProcessor {
    /** Whether {@link #process} has been called. */
    private boolean called = false;

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (!called) {
            called = true;
            try (Writer w =
                    processingEnv.getFiler().createSourceFile("GeneratedDeprecated").openWriter()) {
                w.write("@Deprecated class GeneratedDeprecated {}\n");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return false;
    }
}
