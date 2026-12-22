import com.sun.source.util.TreePath;

import org.checkerframework.javacutil.AbstractTypeProcessor;

import java.util.Collections;
import java.util.Set;

import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;

/** Reports each class and package that {@link AbstractTypeProcessor} passes to it. */
@SupportedAnnotationTypes("*")
public class RecordingProcessor extends AbstractTypeProcessor {
    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    /**
     * Supports the option that the jtreg task passes to every compilation, so that javac does not
     * warn that no processor recognizes it when this is the only processor besides one that claims
     * nothing.
     */
    @Override
    public Set<String> getSupportedOptions() {
        return Collections.singleton("noJreVersionCheck");
    }

    @Override
    public void typeProcess(TypeElement element, TreePath tree) {
        processingEnv
                .getMessager()
                .printMessage(Diagnostic.Kind.NOTE, "typeProcess " + element.getQualifiedName());
    }

    @Override
    public void packageProcess(PackageElement element, TreePath tree) {
        processingEnv
                .getMessager()
                .printMessage(Diagnostic.Kind.NOTE, "packageProcess " + element.getQualifiedName());
    }
}
