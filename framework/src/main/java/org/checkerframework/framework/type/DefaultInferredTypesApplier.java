package org.checkerframework.framework.type;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TypesUtils;

import java.util.Collections;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.WildcardType;

/** Utility class for applying the annotations inferred by dataflow to a given type. */
public class DefaultInferredTypesApplier {

    /**
     * Whether to apply an inferred qualifier even if it is not a subtype of the qualifier it
     * replaces. Usually an inferred qualifier is a subtype of the declared one, but a checker whose
     * dataflow may also widen a type, for example to a nullable type after a comparison with {@code
     * null}, sets this to true.
     */
    private final boolean omitSubtypingCheck;

    /** The qualifier hierarchy of the type factory. */
    private final QualifierHierarchy hierarchy;

    /** The type factory that uses this applier. */
    private final AnnotatedTypeFactory atypeFactory;

    /**
     * Creates an applier that applies an inferred qualifier only if it is a subtype of the
     * qualifier it replaces.
     *
     * @param hierarchy the qualifier hierarchy of {@code atypeFactory}
     * @param atypeFactory the type factory that uses this applier
     */
    public DefaultInferredTypesApplier(
            QualifierHierarchy hierarchy, AnnotatedTypeFactory atypeFactory) {
        this(false, hierarchy, atypeFactory);
    }

    /**
     * Creates an applier.
     *
     * @param omitSubtypingCheck whether to apply an inferred qualifier even if it is not a subtype
     *     of the qualifier it replaces
     * @param hierarchy the qualifier hierarchy of {@code atypeFactory}
     * @param atypeFactory the type factory that uses this applier
     */
    public DefaultInferredTypesApplier(
            boolean omitSubtypingCheck,
            QualifierHierarchy hierarchy,
            AnnotatedTypeFactory atypeFactory) {
        this.omitSubtypingCheck = omitSubtypingCheck;
        this.hierarchy = hierarchy;
        this.atypeFactory = atypeFactory;
    }

    /**
     * For each top in qualifier hierarchy, traverse inferred and copy the required annotations over
     * to type.
     *
     * @param type the type to which annotations are being applied
     * @param inferredSet the type inferred by data flow
     * @param inferredTypeMirror underlying inferred type
     */
    public void applyInferredType(
            AnnotatedTypeMirror type,
            AnnotationMirrorSet inferredSet,
            TypeMirror inferredTypeMirror) {
        if (inferredSet == null) {
            return;
        }
        if (inferredTypeMirror.getKind() == TypeKind.WILDCARD) {
            // Dataflow might infer a wildcard that extends a type variable for types that are
            // actually type variables.  Use the type variable instead.
            while (inferredTypeMirror.getKind() == TypeKind.WILDCARD
                    && (((WildcardType) inferredTypeMirror).getExtendsBound() != null)) {
                inferredTypeMirror = ((WildcardType) inferredTypeMirror).getExtendsBound();
            }
        }
        for (AnnotationMirror top : hierarchy.getTopAnnotations()) {
            AnnotationMirror inferred = hierarchy.findAnnotationInHierarchy(inferredSet, top);

            apply(type, inferred, inferredTypeMirror, top);
        }
    }

    private void apply(
            AnnotatedTypeMirror type,
            AnnotationMirror inferred,
            TypeMirror inferredTypeMirror,
            AnnotationMirror top) {
        AnnotationMirror primary = type.getAnnotationInHierarchy(top);
        if (inferred == null) {
            if (primary == null) {
                // Type doesn't have a primary either, nothing to remove
            } else if (type.getKind() == TypeKind.TYPEVAR) {
                removePrimaryAnnotationTypeVar(
                        (AnnotatedTypeVariable) type, inferredTypeMirror, top, primary);
            } else {
                removePrimaryTypeVarApplyUpperBound(type, inferredTypeMirror, top, primary);
            }
        } else {
            if (primary == null) {
                AnnotationMirrorSet lowerbounds =
                        AnnotatedTypes.findEffectiveLowerBoundAnnotations(hierarchy, type);
                primary = hierarchy.findAnnotationInHierarchy(lowerbounds, top);
            }
            if ((omitSubtypingCheck
                    || hierarchy.isSubtypeShallow(
                            inferred, inferredTypeMirror, primary, type.getUnderlyingType()))) {
                refine(type, inferred);
            }
        }
    }

    /**
     * Replaces the annotation of {@code type} in the hierarchy of {@code anno} with {@code anno}.
     * Does not add an annotation to a type variable among the bounds of an intersection type: a
     * variable of type {@code B & Named} still contains a {@code B} after a refinement.
     *
     * @param type the type to refine; is side-effected by this method
     * @param anno the new annotation
     */
    private static void refine(AnnotatedTypeMirror type, AnnotationMirror anno) {
        if (type.getKind() == TypeKind.INTERSECTION) {
            ((AnnotatedIntersectionType) type).restrictBounds(Collections.singletonList(anno));
        } else {
            type.replaceAnnotation(anno);
        }
    }

    /**
     * Refines {@code type}, which is not a type variable, with a value of a type variable that has
     * no annotation in the hierarchy of {@code top}: the annotation of {@code type} becomes that on
     * the upper bound of the type variable, if it is more precise.
     *
     * @param type the type to refine; is side-effected by this method
     * @param inferredTypeMirror the Java type of the value, a type variable or an intersection type
     *     that has one as a bound
     * @param top the top annotation of the hierarchy
     * @param notInferred the annotation of {@code type} in the hierarchy
     */
    private void removePrimaryTypeVarApplyUpperBound(
            AnnotatedTypeMirror type,
            TypeMirror inferredTypeMirror,
            AnnotationMirror top,
            AnnotationMirror notInferred) {
        if (inferredTypeMirror.getKind() == TypeKind.INTERSECTION) {
            // The upper bound `B & Named` of a captured type variable: a value without annotations
            // is one of the type variable B.
            for (TypeMirror bound : ((IntersectionType) inferredTypeMirror).getBounds()) {
                if (bound.getKind() == TypeKind.TYPEVAR) {
                    inferredTypeMirror = bound;
                    break;
                }
            }
        }
        if (inferredTypeMirror.getKind() != TypeKind.TYPEVAR) {
            throw new BugInCF(
                    "Inferred value should not be missing annotations: " + inferredTypeMirror);
        }
        if (TypesUtils.isCapturedTypeVariable(inferredTypeMirror)) {
            return;
        }

        TypeVariable typeVar = (TypeVariable) inferredTypeMirror;
        AnnotatedTypeVariable typeVariableDecl =
                (AnnotatedTypeVariable) atypeFactory.getFrozenAnnotatedType(typeVar.asElement());
        AnnotationMirror upperBound = typeVariableDecl.getEffectiveAnnotationInHierarchy(top);

        if (omitSubtypingCheck
                || hierarchy.isSubtypeShallow(
                        upperBound, typeVar, notInferred, type.getUnderlyingType())) {
            refine(type, upperBound);
        }
        if (type.getKind() == TypeKind.INTERSECTION) {
            // For `var x`, where the type of the initializer is `B & Named`: the value is one of
            // the type variable B, which has no primary annotation.
            for (AnnotatedTypeMirror bound : ((AnnotatedIntersectionType) type).getBounds()) {
                if (bound.getKind() == TypeKind.TYPEVAR
                        && atypeFactory.types.isSameType(bound.getUnderlyingType(), typeVar)) {
                    apply(bound, null, typeVar, top);
                }
            }
        }
    }

    private void removePrimaryAnnotationTypeVar(
            AnnotatedTypeVariable annotatedTypeVariable,
            TypeMirror inferredTypeMirror,
            AnnotationMirror top,
            AnnotationMirror previousAnnotation) {
        if (inferredTypeMirror.getKind() != TypeKind.TYPEVAR) {
            throw new BugInCF("Missing annos");
        }
        TypeVariable typeVar = (TypeVariable) inferredTypeMirror;
        AnnotatedTypeVariable typeVariableDecl;
        // Whether typeVariableDecl below represents the captured wildcard's own bare
        // type-variable bound directly (true), rather than a reconstruction of the capture
        // itself (false, the general case). This matters below: in the general case,
        // typeVariableDecl mirrors annotatedTypeVariable one-for-one, so its own upper/lower
        // bounds correspond to annotatedTypeVariable's; here, typeVariableDecl itself
        // corresponds to annotatedTypeVariable's upper bound, one level shallower.
        boolean bareCapturedTypeParameter;
        Element bareElement = bareCapturedTypeParameterElement(typeVar);
        if (bareElement != null) {
            // The captured wildcard's own bound is just a type-variable use, with no annotation
            // of its own to lose, so the capture's upper bound is that type variable, or an
            // intersection type that contains it (JLS 5.1.10's glb). Read that type variable's own,
            // already-fully-defaulted declaration directly, instead of re-defaulting against the
            // capture's synthetic element below: that element has no source, so re-defaulting
            // against it applies whatever this checker defaults "no source" code to, which need
            // not match a bare capture's own qualifier.
            bareCapturedTypeParameter = true;
            typeVariableDecl =
                    (AnnotatedTypeVariable) atypeFactory.getFrozenAnnotatedType(bareElement);
        } else if (TypesUtils.isCapturedTypeVariable(typeVar)) {
            bareCapturedTypeParameter = false;
            typeVariableDecl =
                    (AnnotatedTypeVariable)
                            AnnotatedTypeMirror.createType(typeVar, atypeFactory, true);
            atypeFactory.addComputedTypeAnnotations(typeVar.asElement(), typeVariableDecl);
        } else {
            bareCapturedTypeParameter = false;
            typeVariableDecl =
                    (AnnotatedTypeVariable)
                            atypeFactory.getFrozenAnnotatedType(typeVar.asElement());
        }
        AnnotationMirror upperBound = typeVariableDecl.getEffectiveAnnotationInHierarchy(top);
        if (omitSubtypingCheck
                || hierarchy.isSubtypeShallow(
                        upperBound,
                        typeVariableDecl.getUnderlyingType(),
                        previousAnnotation,
                        annotatedTypeVariable.getUnderlyingType())) {
            // TODO: clean up this method and whole class.
            AnnotationMirror ub =
                    bareCapturedTypeParameter
                            // typeVariableDecl is the bound itself here, so its own annotation
                            // (possibly none, for a bare, unannotated type-variable use) is what
                            // belongs on the capture's upper bound -- not the annotation on ITS
                            // upper bound, which would read one level too deep (e.g. Object's
                            // nullability instead of the type variable's own).
                            ? typeVariableDecl.getAnnotationInHierarchy(top)
                            : typeVariableDecl.getUpperBound().getAnnotationInHierarchy(top);
            AnnotationMirror lb = typeVariableDecl.getLowerBound().getAnnotationInHierarchy(top);
            AnnotatedTypeMirror atvUB = annotatedTypeVariable.getUpperBound();
            AnnotatedTypeMirror atvLB = annotatedTypeVariable.getLowerBound();
            AnnotationMirror atvUBAnno = atvUB.getAnnotationInHierarchy(top);
            AnnotationMirror atvLBAnno = atvLB.getAnnotationInHierarchy(top);

            annotatedTypeVariable.removeAnnotationInHierarchy(top);
            atvUB.addAnnotation(atvUBAnno);
            atvLB.addAnnotation(atvLBAnno);
            apply(atvUB, ub, typeVar.getUpperBound(), top);
            apply(atvLB, lb, typeVar.getLowerBound(), top);
        }
    }

    /**
     * If {@code typeVar} is a captured type variable whose captured wildcard is {@code ? extends V}
     * for some unannotated, bare type-variable use {@code V} (so the captured upper bound is {@code
     * V}, or an intersection type that contains it, per JLS 5.1.10's glb), returns {@code V}'s
     * element. Otherwise -- including for {@code ? super}, an annotated bound, a bound that isn't a
     * bare type-variable use, or a {@code typeVar} that isn't a captured type variable at all --
     * returns {@code null}. A {@code ? super V} wildcard's captured upper bound is not {@code V}'s
     * own bound, so it must not take this fast path; an annotated bound such as {@code ? extends @A
     * V} must not either, since reading {@code V}'s own declaration would silently drop the
     * explicit {@code @A}.
     *
     * @param typeVar the type variable to inspect
     * @return the element of the bare, unannotated {@code ? extends} type-variable bound, or {@code
     *     null}
     */
    private static @Nullable Element bareCapturedTypeParameterElement(TypeVariable typeVar) {
        WildcardType wildcard = TypesUtils.getCapturedWildcard(typeVar);
        if (wildcard == null) {
            return null;
        }
        TypeMirror extendsBound = wildcard.getExtendsBound();
        if (extendsBound == null
                || extendsBound.getKind() != TypeKind.TYPEVAR
                || !extendsBound.getAnnotationMirrors().isEmpty()) {
            return null;
        }
        return ((TypeVariable) extendsBound).asElement();
    }
}
