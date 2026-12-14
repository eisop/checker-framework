package org.checkerframework.checker.testchecker.polyresolver;

import org.checkerframework.checker.tainting.TaintingAnnotatedTypeFactory;
import org.checkerframework.checker.tainting.qual.PolyTainted;
import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.poly.DefaultQualifierPolymorphism;
import org.checkerframework.framework.type.poly.QualifierPolymorphism;
import org.checkerframework.javacutil.AnnotationBuilder;

import java.lang.annotation.Annotation;
import java.util.HashSet;
import java.util.Set;

/**
 * The type factory of {@link PolyResolverChecker}. Its qualifier polymorphism overrides only the
 * two-argument {@code resolve} for member references, and makes the result of every member
 * reference {@code @Untainted}, which makes it observable whether the override runs.
 */
public class PolyResolverAnnotatedTypeFactory extends TaintingAnnotatedTypeFactory {

    /**
     * Creates a PolyResolverAnnotatedTypeFactory.
     *
     * @param checker the checker
     */
    public PolyResolverAnnotatedTypeFactory(BaseTypeChecker checker) {
        super(checker);
    }

    @Override
    protected Set<Class<? extends Annotation>> createSupportedTypeQualifiers() {
        Set<Class<? extends Annotation>> qualifiers = new HashSet<>();
        qualifiers.add(Tainted.class);
        qualifiers.add(Untainted.class);
        qualifiers.add(PolyTainted.class);
        return qualifiers;
    }

    @Override
    protected QualifierPolymorphism createQualifierPolymorphism() {
        return new DefaultQualifierPolymorphism(processingEnv, this) {
            @Override
            public void resolve(
                    AnnotatedExecutableType functionalInterface,
                    AnnotatedExecutableType memberReference) {
                super.resolve(functionalInterface, memberReference);
                memberReference
                        .getReturnType()
                        .replaceAnnotation(
                                AnnotationBuilder.fromClass(getElementUtils(), Untainted.class));
            }
        };
    }
}
