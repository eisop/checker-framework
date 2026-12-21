import com.sun.source.util.TreePath;

import org.checkerframework.javacutil.AbstractTypeProcessor;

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
