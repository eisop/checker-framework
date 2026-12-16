package org.checkerframework.checker.nullness;

import com.sun.source.tree.Tree;

import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeParameterBounds;
import org.checkerframework.javacutil.AnnotationMirrorSet;

import java.util.ArrayList;
import java.util.List;

/** The visitor for the KeyFor Checker. */
public class KeyForVisitor extends BaseTypeVisitor<KeyForAnnotatedTypeFactory> {

    /**
     * Creates a new KeyForVisitor.
     *
     * @param checker the KeyFor Checker
     */
    public KeyForVisitor(BaseTypeChecker checker) {
        super(checker);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Only the upper bound of each type parameter is checked. A lower bound in the KeyFor
     * hierarchy is {@code @UnknownKeyFor} by default, so that {@code null} can be assigned to a
     * variable whose type is a type variable. Comparing that lower bound with the type argument
     * would reject every {@code @KeyFor} type argument and every captured wildcard of a JDK type,
     * whose lower bound is {@code @KeyForBottom}. The Nullness Checker already prevents storing
     * {@code null} where the type argument is non-null.
     */
    @Override
    protected void checkTypeArguments(
            Tree toptree,
            List<? extends AnnotatedTypeParameterBounds> paramBounds,
            List<? extends AnnotatedTypeMirror> typeargs,
            List<? extends Tree> typeargTrees,
            CharSequence typeOrMethodName,
            List<?> paramNames) {
        List<AnnotatedTypeParameterBounds> upperBoundsOnly = new ArrayList<>(paramBounds.size());
        AnnotationMirrorSet bottom = AnnotationMirrorSet.singleton(atypeFactory.KEYFORBOTTOM);
        for (AnnotatedTypeParameterBounds bounds : paramBounds) {
            upperBoundsOnly.add(
                    new AnnotatedTypeParameterBounds(
                            bounds.getUpperBound(), atypeFactory.getAnnotatedNullType(bottom)));
        }
        super.checkTypeArguments(
                toptree, upperBoundsOnly, typeargs, typeargTrees, typeOrMethodName, paramNames);
    }
}
