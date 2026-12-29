package org.checkerframework.framework.util.typeinference8.types;

import org.checkerframework.checker.nullness.qual.Nullable;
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
     * True if this use has a primary annotation and none of its annotations is polymorphic. Then
     * the primary annotations of the variable are irrelevant for this use. For a polymorphic
     * qualifier, they are used as an approximation of its instantiation.
     */
    private final boolean hasOnlyFixedAnnos;

    /** The bottom annotations for each hierarchy that has a primary annotation on this use. */
    private final Set<AnnotationMirror> bots;

    /** The top annotations for each hierarchy that has a primary annotation on this use. */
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
        boolean hasPolymorphicAnno = false;
        if (hasPrimaryAnno) {
            for (AnnotationMirror anno : type.getAnnotations()) {
                bots.add(qh.getBottomAnnotation(anno));
                tops.add(qh.getTopAnnotation(anno));
                hasPolymorphicAnno |= qh.isPolymorphicQualifier(anno);
            }
        }
        this.hasOnlyFixedAnnos = hasPrimaryAnno && !hasPolymorphicAnno;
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
        if (!hasPrimaryAnno) {
            return ignoreAnnotations ? ignoreAnnotations(instantiation, null) : instantiation;
        }
        // The use's primary annotation applies to the instantiation, as in TypeVariableSubstitutor:
        // otherwise the bound `T <: @Nullable E` of `class C<E, T extends @Nullable E>` would
        // become `T <: X` after E := X. A polymorphic qualifier is a qualifier variable (see
        // #getQualifiers), which has its own bounds. It is not copied, but it does replace the
        // qualifier of the instantiation, which is therefore ignored.
        QualifierHierarchy qh = context.typeFactory.getQualifierHierarchy();
        AnnotationMirrorSet annos = new AnnotationMirrorSet();
        for (AnnotationMirror anno : type.getAnnotations()) {
            if (!qh.isPolymorphicQualifier(anno)) {
                annos.add(anno);
            }
        }
        AnnotatedTypeMirror atm = instantiation.getAnnotatedType().deepCopy();
        atm.replaceAnnotations(annos);
        return new ProperType(
                atm,
                instantiation.getJavaType(),
                qualifierVars,
                context,
                ignoreAnnotations || !hasOnlyFixedAnnos);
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
     * Returns true if this use has a primary annotation, which replaces the primary annotation of
     * the variable.
     *
     * @return true if this use has a primary annotation
     */
    /*package-private*/ boolean hasPrimaryAnno() {
        return hasPrimaryAnno;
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
     * Adds a bound for this variable, is this use does not have a primary annotation.
     *
     * @param parent the constraint whose reduction created this bound
     * @param kind the kind of bound
     * @param bound the type of the bound
     */
    public void addBound(Constraint parent, BoundKind kind, AbstractType bound) {
        if (!hasPrimaryAnno) {
            variable.getBounds().addBound(parent, kind, bound);
        } else {
            // If the use has a primary annotation, then mark the bound so that the annotations will
            // be ignored. Also, set to bottom or top, unless the bound is a type variable. This way
            // if all the bounds of a variable have annotations to be ignored, the instantiation of
            // that variable is as flexible as possible.
            VariableBounds variableBounds = variable.getBounds();
            if (kind == BoundKind.LOWER && !hasOnlyFixedAnnos && !bound.ignoreAnnotations) {
                // The qualifier of the bound, such as that of an argument, is a bound on the
                // polymorphic qualifier of this use instead of on the variable.
                variableBounds.addQualifierVarLowerBounds(bound.getQualifiers(), getQualifiers());
            }
            if (bound.getTypeKind() == TypeKind.TYPEVAR && kind == BoundKind.EQUAL) {
                variableBounds.addBound(
                        parent,
                        kind,
                        ignoreAnnotations(bound, bound.isUseOfVariable() ? tops : null));
            } else {
                if (kind != BoundKind.LOWER) {
                    variableBounds.addBound(
                            parent, BoundKind.UPPER, ignoreAnnotations(bound, tops));
                }
                if (kind != BoundKind.UPPER) {
                    variableBounds.addBound(
                            parent, BoundKind.LOWER, ignoreAnnotations(bound, bots));
                }
            }
        }
    }

    /**
     * Returns a copy of {@code bound} whose annotations are ignored.
     *
     * @param bound a bound
     * @param annos the primary annotations of the copy in the hierarchies in which this use has a
     *     primary annotation, or null to keep those of {@code bound}. For a use of a variable, they
     *     are only set if {@link #hasOnlyFixedAnnos}.
     * @return a copy of {@code bound} whose annotations are ignored
     */
    private AbstractType ignoreAnnotations(
            AbstractType bound, @Nullable Set<AnnotationMirror> annos) {
        AnnotatedTypeMirror copy = bound.getAnnotatedType().deepCopy();
        if (annos != null && (hasOnlyFixedAnnos || !bound.isUseOfVariable())) {
            copy.replaceAnnotations(annos);
        }
        return bound.create(copy, bound.getJavaType(), true);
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
