package org.checkerframework.framework.util.typeinference8.types;

import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.javacutil.AnnotationUtils;

import javax.lang.model.element.AnnotationMirror;

/**
 * A wrapper around an {@link AnnotationMirror}.
 *
 * <p>Do NOT override {@code equals} or {@code hashCode} in this class. The constraint inference
 * engine relies on identity-based equality for {@code Qualifier} wrappers to properly track
 * constraint graphs without inappropriately deduplicating them.
 */
public class Qualifier extends AbstractQualifier {

    /** The annotation. */
    private final AnnotationMirror annotation;

    /**
     * A wrapper around an {@link AnnotationMirror}.
     *
     * @param annotation the annotation
     * @param context the context
     */
    protected Qualifier(AnnotationMirror annotation, Java8InferenceContext context) {
        super(annotation, context);
        this.annotation = annotation;
    }

    /**
     * Returns the annotation.
     *
     * @return the annotation
     */
    public AnnotationMirror getAnnotation() {
        return annotation;
    }

    @Override
    public AnnotationMirror getInstantiation() {
        return annotation;
    }

    @Override
    public String toString() {
        return AnnotationUtils.toStringSimple(annotation);
    }
}
