package org.checkerframework.checker.testchecker.lubglb;

import org.checkerframework.checker.fenum.FenumAnnotatedTypeFactory;
import org.checkerframework.checker.fenum.FenumChecker;
import org.checkerframework.checker.fenum.FenumVisitor;
import org.checkerframework.checker.fenum.qual.Fenum;
import org.checkerframework.checker.fenum.qual.FenumBottom;
import org.checkerframework.checker.fenum.qual.FenumTop;
import org.checkerframework.checker.fenum.qual.FenumUnqualified;
import org.checkerframework.checker.fenum.qual.PolyFenum;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationUtils;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.util.Elements;

/**
 * This class tests the implementations of the least upper bound and of the greatest lower bound in
 * the Fake Enum Checker. Every pair of qualifiers is tested in both orders.
 */
public class FenumLubGlbChecker extends FenumChecker {

    /** Creates a FenumLubGlbChecker. */
    public FenumLubGlbChecker() {}

    @Override
    protected BaseTypeVisitor<?> createSourceVisitor() {
        return new FenumVisitor(this) {
            @Override
            protected FenumAnnotatedTypeFactory createTypeFactory() {
                return new FenumLubGlbAnnotatedTypeFactory(checker);
            }
        };
    }

    /**
     * A type factory that lists the qualifiers, which are otherwise looked up relative to the
     * package of the checker.
     */
    private static class FenumLubGlbAnnotatedTypeFactory extends FenumAnnotatedTypeFactory {

        /**
         * Creates a FenumLubGlbAnnotatedTypeFactory.
         *
         * @param checker the checker
         */
        FenumLubGlbAnnotatedTypeFactory(BaseTypeChecker checker) {
            super(checker);
        }

        @Override
        protected Set<Class<? extends Annotation>> createSupportedTypeQualifiers() {
            return new HashSet<>(
                    Arrays.asList(
                            FenumTop.class,
                            Fenum.class,
                            FenumUnqualified.class,
                            PolyFenum.class,
                            FenumBottom.class));
        }
    }

    /**
     * Throws an exception if {@code lub} is not the least upper bound, or {@code glb} is not the
     * greatest lower bound, of {@code anno1} and {@code anno2}, in either order.
     *
     * @param anno1 a qualifier
     * @param anno2 a qualifier
     * @param lub the expected least upper bound
     * @param glb the expected greatest lower bound
     */
    private void lubGlbAssert(
            AnnotationMirror anno1,
            AnnotationMirror anno2,
            AnnotationMirror lub,
            AnnotationMirror glb) {
        QualifierHierarchy qualHierarchy =
                ((BaseTypeVisitor<?>) visitor).getTypeFactory().getQualifierHierarchy();
        sameAssert(
                "LUB",
                anno1,
                anno2,
                qualHierarchy.leastUpperBoundQualifiersOnly(anno1, anno2),
                lub);
        sameAssert(
                "LUB",
                anno2,
                anno1,
                qualHierarchy.leastUpperBoundQualifiersOnly(anno2, anno1),
                lub);
        sameAssert(
                "GLB",
                anno1,
                anno2,
                qualHierarchy.greatestLowerBoundQualifiersOnly(anno1, anno2),
                glb);
        sameAssert(
                "GLB",
                anno2,
                anno1,
                qualHierarchy.greatestLowerBoundQualifiersOnly(anno2, anno1),
                glb);
    }

    /**
     * Throws an exception if {@code actual} is not the same as {@code expected}.
     *
     * @param operation the name of the operation
     * @param anno1 the first operand
     * @param anno2 the second operand
     * @param actual the result of the operation
     * @param expected the expected result
     */
    private static void sameAssert(
            String operation,
            AnnotationMirror anno1,
            AnnotationMirror anno2,
            AnnotationMirror actual,
            AnnotationMirror expected) {
        if (!AnnotationUtils.areSame(expected, actual)) {
            throw new AssertionError(
                    String.format(
                            "%s of %s and %s should be %s, but is %s",
                            operation, anno1, anno2, expected, actual));
        }
    }

    @Override
    public void initChecker() {
        super.initChecker();

        Elements elements = getElementUtils();
        AnnotationMirror top = AnnotationBuilder.fromClass(elements, FenumTop.class);
        AnnotationMirror unqualified =
                AnnotationBuilder.fromClass(elements, FenumUnqualified.class);
        AnnotationMirror poly = AnnotationBuilder.fromClass(elements, PolyFenum.class);
        AnnotationMirror bottom = AnnotationBuilder.fromClass(elements, FenumBottom.class);
        AnnotationMirror fenumA = fenum(elements, "A");
        AnnotationMirror fenumA2 = fenum(elements, "A");
        AnnotationMirror fenumB = fenum(elements, "B");

        lubGlbAssert(fenumA, fenumA, fenumA, fenumA);
        lubGlbAssert(fenumA, fenumA2, fenumA, fenumA);
        lubGlbAssert(fenumA, fenumB, top, bottom);
        lubGlbAssert(fenumA, top, top, fenumA);
        lubGlbAssert(fenumA, bottom, fenumA, bottom);
        lubGlbAssert(fenumA, unqualified, top, bottom);
        lubGlbAssert(fenumA, poly, top, bottom);
    }

    /**
     * Returns a {@code @Fenum} annotation.
     *
     * @param elements the element utilities
     * @param value the name of the fake enumeration
     * @return {@code @Fenum(value)}
     */
    private static AnnotationMirror fenum(Elements elements, String value) {
        return AnnotationBuilder.fromClass(
                elements, Fenum.class, AnnotationBuilder.elementNamesValues("value", value));
    }
}
