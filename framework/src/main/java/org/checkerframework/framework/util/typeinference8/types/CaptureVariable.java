package org.checkerframework.framework.util.typeinference8.types;

import com.sun.source.tree.ExpressionTree;

import org.checkerframework.checker.interning.qual.Interned;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.typeinference8.constraint.ConstraintSet;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.framework.util.typeinference8.util.Theta;
import org.checkerframework.javacutil.AnnotationMirrorSet;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.type.TypeVariable;

/** Variables created as a part of a capture bound. */
@Interned public class CaptureVariable extends Variable {

    /**
     * The wildcard that this variable captures, or null if the captured type argument is not a
     * wildcard.
     */
    private final @Nullable AbstractType capturedWildcard;

    /**
     * Creates a captured variable.
     *
     * @param type the annotated type variable that is captured
     * @param typeVariableJava the type variable that is captured
     * @param invocation invocation expression for the variable
     * @param context the context
     * @param map a mapping from type variable to inference variable
     * @param capturedWildcard the wildcard that this variable captures, or null if the captured
     *     type argument is not a wildcard
     */
    CaptureVariable(
            AnnotatedTypeVariable type,
            TypeVariable typeVariableJava,
            ExpressionTree invocation,
            Java8InferenceContext context,
            Theta map,
            @Nullable AbstractType capturedWildcard) {
        super(type, typeVariableJava, invocation, context, map, context.getNextCaptureVariableId());
        this.capturedWildcard = capturedWildcard;
    }

    /**
     * Returns the wildcard that this variable captures, or null if the captured type argument is
     * not a wildcard.
     *
     * @return the wildcard that this variable captures, or null
     */
    public @Nullable AbstractType getCapturedWildcard() {
        return capturedWildcard;
    }

    /**
     * Returns the annotations of the lower bound of the captured type variable that this variable
     * stands for, if this variable captures a wildcard without an explicit lower bound. As in
     * capture conversion of a proper type (see {@link
     * org.checkerframework.framework.type.AnnotatedTypeFactory#applyCaptureConversion}), they are
     * the annotations of the least upper bound of the lower bound of the type parameter and the
     * lower bound of the wildcard.
     *
     * <p>Unlike the qualifier lower bounds of this variable, these annotations do not include the
     * lower bounds of the variables that this variable is a bound of: the lower bound of a captured
     * type variable depends only on the captured type.
     *
     * <p>If either lower bound has a polymorphic qualifier, this method returns null. Inference
     * postpones resolving a polymorphic qualifier if the argument for the polymorphic formal
     * parameter is a poly expression, so the qualifier may not be resolved yet. It may also be
     * resolved already, to a polymorphic qualifier of the enclosing method. The two cannot be told
     * apart here, so this method returns null for both.
     *
     * @return the annotations of the lower bound of the captured type variable, or null if this
     *     variable does not capture a wildcard, the wildcard has an explicit lower bound, the
     *     annotations of the wildcard are ignored, or either lower bound has a polymorphic
     *     qualifier
     */
    public @Nullable AnnotationMirrorSet getCapturedLowerBoundAnnotations() {
        if (capturedWildcard == null
                || capturedWildcard.ignoreAnnotations
                || capturedWildcard.isLowerBoundedWildcard()) {
            return null;
        }
        AnnotatedTypeMirror typeParameterLowerBound = typeVariable.getLowerBound();
        AnnotatedTypeMirror wildcardLowerBound =
                ((AnnotatedWildcardType) capturedWildcard.getAnnotatedType()).getSuperBound();
        QualifierHierarchy qualHierarchy = context.typeFactory.getQualifierHierarchy();
        if (hasPolymorphicQualifier(typeParameterLowerBound, qualHierarchy)
                || hasPolymorphicQualifier(wildcardLowerBound, qualHierarchy)) {
            return null;
        }
        return AnnotatedTypes.leastUpperBound(
                        context.typeFactory, typeParameterLowerBound, wildcardLowerBound)
                .getAnnotations();
    }

    /**
     * Returns true if the primary annotations of {@code type} include a polymorphic qualifier.
     *
     * @param type an annotated type
     * @param qualHierarchy the qualifier hierarchy
     * @return true if the primary annotations of {@code type} include a polymorphic qualifier
     */
    private static boolean hasPolymorphicQualifier(
            AnnotatedTypeMirror type, QualifierHierarchy qualHierarchy) {
        for (AnnotationMirror anno : type.getAnnotations()) {
            if (qualHierarchy.isPolymorphicQualifier(anno)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return String.format("captured %s from %s", typeVariableJava, invocation);

        // Uncomment for easier to read names for debugging.
        //    // Use "b" instead of "a" like super so it is apparent that this is a capture
        // variable.
        //    if (variableBounds.hasInstantiation()) {
        //      return "b" + id + " := " + variableBounds.getInstantiation();
        //    }
        //    return "b" + id;
    }

    /**
     * Returns the constraints generated when incorporating a capture bound. See JLS 18.3.2.
     *
     * @param Ai the captured type argument
     * @param Bi the bound of the type variable
     * @return constraints generated when incorporating a capture bound
     */
    public ConstraintSet getWildcardConstraints(AbstractType Ai, AbstractType Bi) {
        return variableBounds.getWildcardConstraints(Ai, Bi);
    }

    @Override
    public boolean isCaptureVariable() {
        return true;
    }
}
