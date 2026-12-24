package org.checkerframework.framework.util.typeinference8.types;

import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.util.typeinference8.constraint.Constraint;
import org.checkerframework.framework.util.typeinference8.types.VariableBounds.BoundKind;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.javacutil.AnnotationMirrorMap;
import org.checkerframework.javacutil.AnnotationMirrorSet;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;

/**
 * A use of an inference variable. This class keeps track of whether the use of this variable has a
 * primary annotation.
 */
public class UseOfVariable extends AbstractType {

    /** The variable that this is a use of. */
    private final Variable variable;

    /** True if this use has a primary annotation. */
    private final boolean hasPrimaryAnno;

    /**
     * The bottom annotations for each hierarchy that has a primary annotation on this use, or for
     * every hierarchy if this use has no primary annotation and its annotations are ignored.
     */
    private final Set<AnnotationMirror> bots;

    /**
     * The top annotations for each hierarchy that has a primary annotation on this use, or for
     * every hierarchy if this use has no primary annotation and its annotations are ignored.
     */
    private final Set<AnnotationMirror> tops;

    /** The annotated type variable for this use. */
    private final AnnotatedTypeVariable type;

    /** A mapping from polymorphic annotation to {@link QualifierVar}. */
    private final AnnotationMirrorMap<QualifierVar> qualifierVars;

    /**
     * Creates a use of a variable.
     *
     * @param type annotated type variable for this use
     * @param variable variable that this is a use of
     * @param qualifierVars a mapping from polymorphic annotation to {@link QualifierVar}
     * @param context the context
     * @param ignoreAnnotations true if the annotations on this type should be ignored
     */
    public UseOfVariable(
            AnnotatedTypeVariable type,
            Variable variable,
            AnnotationMirrorMap<QualifierVar> qualifierVars,
            Java8InferenceContext context,
            boolean ignoreAnnotations) {
        super(context, ignoreAnnotations);
        QualifierHierarchy qh = context.typeFactory.getQualifierHierarchy();
        this.qualifierVars = qualifierVars;
        this.variable = variable;
        this.type = type.deepCopy();
        this.hasPrimaryAnno = !type.getAnnotations().isEmpty();
        this.bots = new AnnotationMirrorSet();
        this.tops = new AnnotationMirrorSet();
        if (hasPrimaryAnno) {
            for (AnnotationMirror anno : type.getAnnotations()) {
                bots.add(qh.getBottomAnnotation(anno));
                tops.add(qh.getTopAnnotation(anno));
            }
        } else if (ignoreAnnotations) {
            bots.addAll(qh.getBottomAnnotations());
            tops.addAll(qh.getTopAnnotations());
        }
    }

    @Override
    public AbstractType create(
            AnnotatedTypeMirror atm, TypeMirror type, boolean ignoreAnnotations) {
        return InferenceType.create(
                atm, type, variable.map, qualifierVars, context, ignoreAnnotations);
    }

    @Override
    public boolean isObject() {
        return false;
    }

    @Override
    public List<ProperType> getTypeParameterBounds() {
        return null;
    }

    @Override
    public UseOfVariable capture(Java8InferenceContext context) {
        return this;
    }

    @Override
    public UseOfVariable getErased() {
        return this;
    }

    @Override
    public TypeVariable getJavaType() {
        return variable.typeVariable.getUnderlyingType();
    }

    @Override
    public AnnotatedTypeVariable getAnnotatedType() {
        return type;
    }

    @Override
    public Kind getKind() {
        return Kind.USE_OF_VARIABLE;
    }

    /**
     * Returns an unmodifiable singleton set containing this variable.
     *
     * @return an unmodifiable singleton set containing this variable
     */
    @Override
    public Set<Variable> getInferenceVariables() {
        return Collections.singleton(variable);
    }

    @Override
    public AbstractType applyInstantiations() {
        ProperType instantiation = this.variable.getInstantiation();
        if (instantiation == null) {
            return this;
        }
        if (ignoreAnnotations) {
            // The annotations of the instantiation are those of the variable, not of this use.
            return instantiation.ignoreAnnotations
                    ? instantiation
                    : instantiation.create(
                            instantiation.getAnnotatedType(), instantiation.getJavaType(), true);
        }
        if (!hasPrimaryAnno) {
            return instantiation;
        }
        // The use's primary annotation applies to the instantiation, as in TypeVariableSubstitutor:
        // otherwise the bound `T <: @Nullable E` of `class C<E, T extends @Nullable E>` would
        // become `T <: X` after E := X. A polymorphic qualifier is a qualifier variable (see
        // #getQualifiers), not a qualifier of the instantiation, so it is not copied.
        QualifierHierarchy qh = context.typeFactory.getQualifierHierarchy();
        AnnotationMirrorSet annos = new AnnotationMirrorSet();
        for (AnnotationMirror anno : type.getAnnotations()) {
            if (!qh.isPolymorphicQualifier(anno)) {
                annos.add(anno);
            }
        }
        if (annos.isEmpty()) {
            return instantiation;
        }
        AnnotatedTypeMirror atm = instantiation.getAnnotatedType().deepCopy();
        atm.replaceAnnotations(annos);
        return new ProperType(atm, instantiation.getJavaType(), qualifierVars, context, false);
    }

    /**
     * Returns the variable that this is a use of.
     *
     * @return the variable that this is a use of
     */
    public Variable getVariable() {
        return variable;
    }

    /**
     * Set whether this use has a throws bound.
     *
     * @param hasThrowsBound true if this use has a throws bound
     */
    public void setHasThrowsBound(boolean hasThrowsBound) {
        variable.getBounds().setHasThrowsBound(hasThrowsBound);
    }

    /**
     * Adds a qualifier bound for this variable, is this use does not have a primary annotation.
     *
     * @param kind the kind of bound
     * @param annotations the qualifiers to add
     */
    public void addQualifierBound(BoundKind kind, Set<AbstractQualifier> annotations) {
        if (!hasPrimaryAnno) {
            variable.getBounds().addQualifierBound(kind, annotations);
        }
    }

    /**
     * Adds a bound for this variable. If this use has a primary annotation or its annotations are
     * ignored, the annotations of the bound say nothing about the variable, so they are ignored.
     *
     * @param parent the constraint whose reduction created this bound
     * @param kind the kind of bound
     * @param bound the type of the bound
     */
    public void addBound(Constraint parent, BoundKind kind, AbstractType bound) {
        if (!hasPrimaryAnno && !ignoreAnnotations) {
            variable.getBounds().addBound(parent, kind, bound);
        } else {
            // If the use has a primary annotation, then mark the bound so that the annotations will
            // be ignored. The same holds if the annotations of the use are ignored: such a use is
            // a bound of a variable that was added through a use with a primary annotation, as S in
            // `@Nullable T <: S`, which gives T the upper bound S without its annotations.
            // Also, set to bottom or top, unless the bound is a type variable. This way
            // if all the bounds of a variable have annotations to be ignored, the instantiation of
            // that variable is as flexable as possible.
            AnnotatedTypeMirror boundCopyATM = bound.getAnnotatedType().deepCopy();
            AbstractType boundCopy = bound.create(boundCopyATM, bound.getJavaType(), true);
            if (boundCopyATM.getKind() == TypeKind.TYPEVAR && kind == BoundKind.EQUAL) {
                variable.getBounds().addBound(parent, kind, boundCopy);
            } else if (kind == BoundKind.LOWER) {
                boundCopyATM.replaceAnnotations(bots);
                variable.getBounds().addBound(parent, kind, boundCopy);
            } else if (kind == BoundKind.UPPER) {
                boundCopyATM.replaceAnnotations(tops);
                variable.getBounds().addBound(parent, kind, boundCopy);
            } else {
                boundCopyATM.replaceAnnotations(tops);
                variable.getBounds().addBound(parent, BoundKind.UPPER, boundCopy);

                AnnotatedTypeMirror boundCopyATM2 = bound.getAnnotatedType().deepCopy();
                AbstractType boundCopy2 = bound.create(boundCopyATM2, bound.getJavaType(), true);
                boundCopyATM2.replaceAnnotations(bots);
                variable.getBounds().addBound(parent, BoundKind.LOWER, boundCopy2);
            }
        }
    }

    @Override
    public Set<AbstractQualifier> getQualifiers() {
        if (hasPrimaryAnno) {
            return AbstractQualifier.create(
                    getAnnotatedType().getAnnotations(), qualifierVars, context);
        } else {
            return Collections.emptySet();
        }
    }

    @Override
    public String toString() {
        return "use of " + variable + (hasPrimaryAnno ? " with primary" : "");
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }

        UseOfVariable that = (UseOfVariable) o;

        if (hasPrimaryAnno != that.hasPrimaryAnno) {
            return false;
        }
        if (variable != that.variable) {
            return false;
        }
        if (!bots.equals(that.bots)) {
            return false;
        }
        if (!tops.equals(that.tops)) {
            return false;
        }

        return type.equals(that.type);
    }

    /** Cached hash code to prevent repeated recomputation of complex deep-hashes. */
    private int cachedHashCode = 0;

    @Override
    public int hashCode() {
        if (cachedHashCode == 0) {
            int result = super.hashCode();
            result = 31 * result + variable.hashCode();
            result = 31 * result + (hasPrimaryAnno ? 1 : 0);
            result = 31 * result + bots.hashCode();
            result = 31 * result + tops.hashCode();
            result = 31 * result + type.hashCode();
            cachedHashCode = result == 0 ? 1 : result;
        }
        return cachedHashCode;
    }
}
