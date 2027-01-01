package org.checkerframework.framework.util.typeinference8.types;

import com.sun.source.tree.ExpressionTree;

import org.checkerframework.checker.interning.qual.Interned;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.util.typeinference8.types.VariableBounds.BoundKind;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.framework.util.typeinference8.util.Theta;
import org.checkerframework.javacutil.AnnotationMirrorMap;
import org.checkerframework.javacutil.TypesUtils;

import java.util.Iterator;
import java.util.Set;

import javax.lang.model.element.Element;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.Types;

/**
 * An inference variable. It corresponds to a type argument for a particular method invocation, new
 * class tree or method reference that needs to be inferred.
 */
@Interned public class Variable {

    /** Bounds of this variable. */
    protected final VariableBounds variableBounds;

    /** Identification number. Used only to make debugging easier. */
    protected final int id;

    /**
     * The expression for which this variable is being solved. Used to differentiate inference
     * variables for two different invocations of the same method or constructor. This is set during
     * inference.
     */
    protected final ExpressionTree invocation;

    /** Type variable for which the instantiation of this variable is a type argument, */
    protected final TypeVariable typeVariableJava;

    /** Type variable for which the instantiation of this variable is a type argument, */
    protected final AnnotatedTypeVariable typeVariable;

    /** A mapping from type variable to inference variable. */
    protected final Theta map;

    /** The context. */
    protected final Java8InferenceContext context;

    /** Compute the hash code only once. */
    private final int hashCode;

    /**
     * Creates a variable.
     *
     * @param typeVariable an annotated type variable
     * @param typeVariableJava a java type variable
     * @param invocation the invocation for which this variable is a type argument for
     * @param context the context
     * @param map a mapping from type variable to inference variable
     */
    Variable(
            AnnotatedTypeVariable typeVariable,
            TypeVariable typeVariableJava,
            ExpressionTree invocation,
            Java8InferenceContext context,
            Theta map) {
        this(typeVariable, typeVariableJava, invocation, context, map, context.getNextVariableId());
    }

    /**
     * Creates a variable.
     *
     * @param typeVariable an annotated type variable
     * @param typeVariableJava a java type variable
     * @param invocation the invocation for which this variable is a type argument for
     * @param context the context
     * @param map a mapping from type variable to inference variable
     * @param id a unique number for this variable
     */
    @SuppressWarnings({
        "interning:argument", // "this" is interned
        "this-escape"
    })
    protected Variable(
            AnnotatedTypeVariable typeVariable,
            TypeVariable typeVariableJava,
            ExpressionTree invocation,
            Java8InferenceContext context,
            Theta map,
            int id) {
        this.context = context;
        assert typeVariable != null;
        this.variableBounds = new VariableBounds(this, context);
        this.typeVariableJava = typeVariableJava;
        this.typeVariable = typeVariable;
        this.invocation = invocation;
        this.map = map;
        this.id = id;
        // TODO: not clear why this issue is raised.
        @SuppressWarnings("interning:method.invocation.invalid")
        int hc = computeHashCode();
        this.hashCode = hc;
    }

    /**
     * Returns this variable's current bounds.
     *
     * @return this variable's current bounds
     */
    public VariableBounds getBounds() {
        return variableBounds;
    }

    /**
     * Adds the initial bounds to this variable. These are the bounds implied by the upper bounds of
     * the type variable. See end of JLS 18.1.3.
     *
     * @param map used to determine if the bounds refer to another variable
     */
    public void initialBounds(Theta map) {
        TypeMirror upperBound = typeVariable.getUpperBound().getUnderlyingType();
        // If Pl has no TypeBound, the bound {@literal al <: Object} appears in the set. Otherwise,
        // for each type T delimited by & in the TypeBound, the bound {@literal al <: T[P1:=a1,...,
        // Pp:=ap]} appears in the set; if this results in no proper upper bounds for al (only
        // dependencies), then the bound {@literal al <: Object} also appears in the set.
        switch (upperBound.getKind()) {
            case INTERSECTION:
                Iterator<? extends TypeMirror> iter =
                        ((IntersectionType) upperBound).getBounds().iterator();
                for (AnnotatedTypeMirror bound : typeVariable.getUpperBound().directSupertypes()) {
                    AbstractType t1 = InferenceType.create(bound, iter.next(), map, context);
                    variableBounds.addDeclaredBound(t1);
                }
                break;
            default:
                AbstractType t1 =
                        InferenceType.create(
                                typeVariable.getUpperBound(), upperBound, map, context);
                variableBounds.addDeclaredBound(t1);
                break;
        }

        Set<? extends AbstractQualifier> quals =
                AbstractQualifier.create(
                        typeVariable.getLowerBound().getAnnotations(),
                        AnnotationMirrorMap.emptyMap(),
                        context);
        variableBounds.addQualifierBound(BoundKind.LOWER, quals);
    }

    /**
     * Returns a sentence for an error message that says that {@code bound} is a declared bound of
     * this variable's type parameter. If instantiations were applied to the bound, the sentence
     * also has the bound as it is declared, such as {@code Comparable<T>} for {@code
     * Comparable<String>}.
     *
     * @param bound a declared bound of this variable, possibly with instantiations applied to it
     * @return a sentence that says that {@code bound} is a declared bound
     */
    public String describeDeclaredBound(AbstractType bound) {
        AnnotatedTypeMirror declaredBound = getDeclaredBound(bound);
        if (!bound.isProper()
                || declaredBound == null
                || bound.toString().equals(declaredBound.toString())) {
            return bound + " is the declared bound of " + this;
        }
        // The Java type has type parameters without their bounds. The qualifiers are in `bound`.
        TypeMirror declaredType = declaredBound.getUnderlyingType();
        return bound
                + " is an instantiation of "
                + declaredType
                + ", the declared bound of "
                + this;
    }

    /**
     * Returns the declared bound of the type parameter, without any instantiations, that {@code
     * bound} comes from.
     *
     * @param bound a declared bound of this variable, possibly with instantiations applied to it
     * @return the declared bound that {@code bound} comes from, or null if there is none
     */
    private @Nullable AnnotatedTypeMirror getDeclaredBound(AbstractType bound) {
        AnnotatedTypeMirror upperBound = typeVariable.getUpperBound();
        if (upperBound.getKind() != TypeKind.INTERSECTION) {
            return upperBound;
        }
        // The types in an intersection are different classes or interfaces.
        Types types = context.modelTypes;
        TypeMirror erasure = types.erasure(bound.getJavaType());
        for (AnnotatedTypeMirror component : upperBound.directSupertypes()) {
            if (types.isSameType(types.erasure(component.getUnderlyingType()), erasure)) {
                return component;
            }
        }
        return null;
    }

    /**
     * Returns the invocation tree.
     *
     * @return the invocation tree
     */
    public ExpressionTree getInvocation() {
        return invocation;
    }

    @SuppressWarnings("interning:not.interned") // Checking for exact object.
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        Variable variable = (Variable) o;
        return TypesUtils.areSame(typeVariableJava, variable.typeVariableJava)
                && invocation == variable.invocation;
    }

    /**
     * Compute the hash code for this instance.
     *
     * <p>Derived from the same fields that {@link #equals} consults via {@link
     * TypesUtils#areSame(TypeVariable, TypeVariable)}: the type parameter element's simple name and
     * enclosing element, plus the invocation tree. Using {@code typeVariableJava.hashCode()}
     * directly would be incorrect because javac may materialize the same logical type variable as
     * two distinct {@code TypeVariable} instances with different identity hash codes; those two
     * instances would be {@code equals}-true but could have different {@code hashCode}s, violating
     * the contract.
     *
     * @return the hash code
     */
    private int computeHashCode() {
        Element elt = typeVariableJava.asElement();
        int hc = elt.getSimpleName().hashCode();
        hc = 31 * hc + elt.getEnclosingElement().hashCode();
        hc = 31 * hc + invocation.hashCode();
        return hc;
    }

    @Override
    public int hashCode() {
        return hashCode;
    }

    @Override
    public String toString() {
        return String.format("%s from %s", typeVariableJava, invocation);

        // Uncomment for easier to read names for debugging.
        // if (variableBounds.hasInstantiation()) {
        //    return "a" + id + " := " + variableBounds.getInstantiation();
        //  }
        //  return "a" + id;
    }

    /**
     * Returns the instantiation for this variable.
     *
     * @return the instantiation for this variable
     */
    public ProperType getInstantiation() {
        return variableBounds.getInstantiation();
    }

    /** in case the first attempt at resolution fails. */
    public void save() {
        variableBounds.save();
    }

    /**
     * Restore the bounds to the state previously saved. This method is called if the first attempt
     * at resolution fails.
     */
    public void restore() {
        variableBounds.restore();
    }

    /**
     * Returns true if this variable was created for a capture bound.
     *
     * @return true if this variable was created for a capture bound
     */
    public boolean isCaptureVariable() {
        return false;
    }

    /**
     * The Java type variable.
     *
     * @return the Java type variable
     */
    public TypeVariable getJavaType() {
        return typeVariableJava;
    }
}
