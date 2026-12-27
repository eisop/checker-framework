package org.checkerframework.framework.type;

import com.sun.tools.javac.code.Symbol.MethodSymbol;

import org.checkerframework.checker.formatter.qual.FormatMethod;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;
import org.checkerframework.framework.type.visitor.AnnotatedTypeVisitor;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.DeepCopyable;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TypeKindUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.CollectionsPlume;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.NoType;
import javax.lang.model.type.NullType;
import javax.lang.model.type.PrimitiveType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.UnionType;
import javax.lang.model.type.WildcardType;
import javax.lang.model.util.Types;

/**
 * Represents an annotated type in the Java programming language, including:
 *
 * <ul>
 *   <li>{@link AnnotatedPrimitiveType primitive types},
 *   <li>{@link AnnotatedDeclaredType declared types} (class and interface types),
 *   <li>{@link AnnotatedArrayType array types},
 *   <li>{@link AnnotatedTypeVariable type variables},
 *   <li>{@link AnnotatedWildcardType wildcard type arguments},
 *   <li>{@link AnnotatedExecutableType executable types} (their signature and return types),
 *   <li>{@link AnnotatedIntersectionType intersection types},
 *   <li>{@link AnnotatedUnionType union types},
 *   <li>{@link AnnotatedNullType the null type}, and
 *   <li>{@link AnnotatedNoType pseudo-types} corresponding to packages and to the keyword {@code
 *       void}.
 * </ul>
 *
 * <p>To implement operations based on the class of an {@code AnnotatedTypeMirror} object, either
 * use a {@link AnnotatedTypeVisitor visitor} or use the result of the {@link #getKind()} method.
 *
 * <p>This class is mutable. Use methods {@link #shallowCopy()}, {@link #deepCopy()}, {@link
 * #shallowCopy(boolean)}, or {@link #deepCopy(boolean)} to get a shallow or deep copy of an
 * annotated type.
 *
 * @see TypeMirror
 */
public abstract class AnnotatedTypeMirror implements DeepCopyable<AnnotatedTypeMirror> {

    /** The factory to use for lazily creating annotated types. */
    protected final AnnotatedTypeFactory atypeFactory;

    /** The actual type wrapped by this AnnotatedTypeMirror. */
    protected final TypeMirror underlyingType;

    /**
     * Saves the result of {@code underlyingType.toString().hashCode()} to use when computing the
     * hash code of this. (Because AnnotatedTypeMirrors are mutable, the hash code for this cannot
     * be saved.) Call {@link #getUnderlyingTypeHashCode()} rather than using the field directly.
     */
    private int underlyingTypeHashCode = -1;

    /** The annotations on this type. */
    // AnnotationMirror doesn't override Object.hashCode, .equals, so we use
    // the class name of Annotation instead.
    // Caution: Assumes that a type can have at most one AnnotationMirror for any Annotation type.
    protected final AnnotationMirrorSet primaryAnnotations = new AnnotationMirrorSet();

    /**
     * True once this type has been frozen by {@link #freeze()}. A frozen type is effectively
     * immutable: its primary annotations (and those of every type reachable from it) can no longer
     * be changed. This lets the framework share a single frozen instance (for example, a type
     * stored in a cache) without defensively copying it. Mutating a frozen type is a bug; the
     * annotation mutators throw {@link BugInCF} when it is attempted.
     *
     * <p>Lazy initialization of structural components (type-variable and wildcard bounds, type
     * arguments, array component types, executable-type parts) is still permitted on a frozen type;
     * the freshly created components are frozen as they are produced, so the immutability of the
     * whole reachable graph is preserved.
     */
    private boolean frozen = false;

    // /** The explicitly written annotations on this type. */
    // TODO: use this to cache the result once computed? For generic types?
    // protected final AnnotationMirrorSet explicitannotations =
    // new AnnotationMirrorSet();

    /**
     * Constructor for AnnotatedTypeMirror.
     *
     * @param underlyingType the underlying type
     * @param atypeFactory used to create further types and to access global information (Types,
     *     Elements, ...)
     */
    private AnnotatedTypeMirror(TypeMirror underlyingType, AnnotatedTypeFactory atypeFactory) {
        this.underlyingType = underlyingType;
        assert atypeFactory != null;
        this.atypeFactory = atypeFactory;
    }

    // // This class doesn't customize the clone() method; use deepCopy() instead.
    // @Override
    // public AnnotatedTypeMirror clone() { ... }

    /**
     * Creates an empty AnnotatedTypeMirror for the provided type. The result contains no
     * annotations.
     *
     * @param type the underlying type for the resulting AnnotatedTypeMirror
     * @param atypeFactory the type factory that will build the result
     * @param isDeclaration true if the result should represent a declaration, rather than a use, of
     *     a type
     * @return an AnnotatedTypeMirror whose underlying type is {@code type}
     */
    public static AnnotatedTypeMirror createType(
            TypeMirror type, AnnotatedTypeFactory atypeFactory, boolean isDeclaration) {
        if (type == null) {
            throw new BugInCF("AnnotatedTypeMirror.createType: input type must not be null");
        }

        AnnotatedTypeMirror result;
        switch (type.getKind()) {
            case ARRAY:
                result = new AnnotatedArrayType((ArrayType) type, atypeFactory);
                break;
            case DECLARED:
            // An ERROR type is a class whose class file is not on the classpath.  javac reported no
            // error, because it completes such a symbol lazily and never needs it, so treat the
            // type like any other declared type.
            case ERROR:
                result =
                        new AnnotatedDeclaredType((DeclaredType) type, atypeFactory, isDeclaration);
                break;
            case EXECUTABLE:
                result = new AnnotatedExecutableType((ExecutableType) type, atypeFactory);
                break;
            case VOID:
            case PACKAGE:
            case NONE:
                result = new AnnotatedNoType((NoType) type, atypeFactory);
                break;
            case NULL:
                result = new AnnotatedNullType((NullType) type, atypeFactory);
                break;
            case TYPEVAR:
                result =
                        new AnnotatedTypeVariable((TypeVariable) type, atypeFactory, isDeclaration);
                break;
            case WILDCARD:
                result = new AnnotatedWildcardType((WildcardType) type, atypeFactory);
                break;
            case INTERSECTION:
                result = new AnnotatedIntersectionType((IntersectionType) type, atypeFactory);
                break;
            case UNION:
                result = new AnnotatedUnionType((UnionType) type, atypeFactory);
                break;
            default:
                if (type.getKind().isPrimitive()) {
                    result = new AnnotatedPrimitiveType((PrimitiveType) type, atypeFactory);
                    break;
                }
                throw new BugInCF(
                        "AnnotatedTypeMirror.createType: unidentified type "
                                + type
                                + " ("
                                + type.getKind()
                                + ")");
        }
        /*if (jctype.isAnnotated()) {
            result.addAnnotations(jctype.getAnnotationMirrors());
        }*/
        return result;
    }

    @Override
    public final boolean equals(@Nullable Object o) {
        if (o == this) {
            return true;
        }

        if (!(o instanceof AnnotatedTypeMirror)) {
            return false;
        }

        return atypeFactory.equalityComparer.visit(this, (AnnotatedTypeMirror) o, null);
    }

    @Pure
    @Override
    public final int hashCode() {
        return atypeFactory.hashcodeVisitor.compute(this);
    }

    /**
     * Applies a visitor to this type.
     *
     * @param <R> the return type of the visitor's methods
     * @param <P> the type of the additional parameter to the visitor's methods
     * @param v the visitor operating on this type
     * @param p additional parameter to the visitor
     * @return a visitor-specified result
     */
    public abstract <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p);

    /**
     * Returns the {@code kind} of this type.
     *
     * <p>Subclasses whose kind is constant (e.g. {@link AnnotatedDeclaredType}, {@link
     * AnnotatedArrayType}) override this to return the constant directly; this is meaningful for
     * performance because the underlying javac {@code Type#getKind()} on declared types runs {@code
     * Symbol#apiComplete}. Only {@link AnnotatedPrimitiveType} and {@link AnnotatedNoType} fall
     * through to this base implementation; for both, the underlying type's {@code getKind()} is
     * cheap and does not force symbol completion.
     *
     * @return the kind of this type
     */
    public TypeKind getKind() {
        return underlyingType.getKind();
    }

    /**
     * Given a primitive type, return its kind. Given a boxed primitive type, return the
     * corresponding primitive type kind. Otherwise, return null.
     *
     * @return a primitive type kind if this is a primitive type or boxed primitive type; otherwise
     *     null
     */
    public @Nullable TypeKind getPrimitiveKind() {
        return TypeKindUtils.primitiveOrBoxedToTypeKind(getUnderlyingType());
    }

    /**
     * Returns the underlying unannotated Java type, which this wraps.
     *
     * @return the underlying type
     */
    public TypeMirror getUnderlyingType() {
        return underlyingType;
    }

    /**
     * Returns true if this type mirror represents a declaration, rather than a use, of a type.
     *
     * <p>For example, {@code class List<T> { ... }} declares a new type {@code List<T>}, while
     * {@code List<Integer>} is a use of the type.
     *
     * @return true if this represents a declaration
     */
    public boolean isDeclaration() {
        return false;
    }

    public AnnotatedTypeMirror asUse() {
        return this;
    }

    /**
     * Returns true if this type has a primary annotation in the same hierarchy as {@code
     * annotation}.
     *
     * <p>This method does not account for annotations in deep types (type arguments, array
     * components, etc).
     *
     * @param annotation the qualifier hierarchy to check for
     * @return true iff this type has a primary annotation in the same hierarchy as {@code
     *     annotation}
     */
    // typetools: hasPrimaryAnnotationInHierarchy
    public boolean hasAnnotationInHierarchy(AnnotationMirror annotation) {
        return getAnnotationInHierarchy(annotation) != null;
    }

    /**
     * Returns the primary annotation on this type that is in the same hierarchy as {@code
     * annotation}. For {@link AnnotatedTypeVariable}s and {@link AnnotatedWildcardType}s, {@code
     * null} may be returned when the upper bound may have an annotation with that class, so {@link
     * #getEffectiveAnnotationInHierarchy(AnnotationMirror)} should be called instead.
     *
     * <p>This method does not account for annotations in deep types (type arguments, array
     * components, etc).
     *
     * <p>May return null if the receiver is a type variable or a wildcard without a primary
     * annotation, or if the receiver is not yet fully annotated.
     *
     * @param annotation an annotation in the qualifier hierarchy to check for, or an alias for one
     * @return the annotation mirror whose class is named {@code annoNAme} or null
     */
    // typetools: getPrimaryAnnotationInHierarchy
    public @Nullable AnnotationMirror getAnnotationInHierarchy(AnnotationMirror annotation) {
        if (primaryAnnotations.isEmpty()) {
            return null;
        }
        // This can be null if annotation is unrelated to this AnnotatedTypeMirror.
        AnnotationMirror canonical = atypeFactory.asSupportedQualifier(annotation);
        if (canonical == null) {
            return null;
        }
        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
        return qualHierarchy.findAnnotationInSameHierarchy(primaryAnnotations, canonical);
    }

    /**
     * Returns the "effective" annotation from the same hierarchy as {@code annotation}, otherwise
     * returns {@code null}.
     *
     * <p>An effective annotation is the annotation on the type itself, or on the upper/extends
     * bound of a type variable/wildcard (recursively, until a class type is reached).
     *
     * @param annotation an annotation in the qualifier hierarchy to check for, or an alias for one
     * @return an annotation from the same hierarchy as {@code annotation} if present
     */
    public @Nullable AnnotationMirror getEffectiveAnnotationInHierarchy(
            AnnotationMirror annotation) {
        AnnotationMirror canonical = atypeFactory.asSupportedQualifier(annotation);
        if (canonical == null) {
            return null;
        }
        QualifierHierarchy qualHierarchy = this.atypeFactory.getQualifierHierarchy();
        return qualHierarchy.findAnnotationInSameHierarchy(getEffectiveAnnotations(), canonical);
    }

    /**
     * Returns the primary annotations on this type. For {@link AnnotatedTypeVariable}s and {@link
     * AnnotatedWildcardType}s, the returned annotations may be empty or missing annotations in
     * hierarchies, so {@link #getEffectiveAnnotations()} should be called instead.
     *
     * <p>It does not include annotations in deep types (type arguments, array components, etc).
     *
     * <p>To get the single primary annotation in a particular hierarchy, use {@link
     * #getAnnotationInHierarchy}.
     *
     * @return an unmodifiable set of the annotations on this
     */
    // typetools: getPrimaryAnnotations
    // typetools: removed method getPrimaryAnnotation
    public final AnnotationMirrorSet getAnnotations() {
        if (primaryAnnotations.isEmpty()) {
            return AnnotationMirrorSet.emptySet();
        }
        return AnnotationMirrorSet.unmodifiableSet(primaryAnnotations);
    }

    /**
     * Returns the annotations on this type; mutations affect this object, because the return type
     * is an alias of the {@code annotations} field. It does not include annotations in deep types
     * (type arguments, array components, etc).
     *
     * <p>The returned set should not be modified, but for efficiency reasons modification is not
     * prevented. Modifications might break invariants.
     *
     * @return the set of the annotations on this; mutations affect this object
     */
    // typetools: getPrimaryAnnotationsField
    protected final AnnotationMirrorSet getAnnotationsField() {
        return primaryAnnotations;
    }

    /**
     * Returns the "effective" annotations on this type, i.e. the annotations on the type itself, or
     * on the upper/extends bound of a type variable/wildcard (recursively, until a class type is
     * reached). If this is fully-annotated, the returned set will contain one annotation per
     * hierarchy.
     *
     * @return a set of the annotations on this
     */
    // TODO: When the current, deprecated `getAnnotations()` (deprecation date 2023-06-15) is
    // removed, rename all the "getEffectiveAnnotation...()" methods to just "getAnnotation...()".
    // EISOP will not do this renaming, it would introduce inconsistent behavior with how
    // getAnnotations in javac APIs works.
    // Removed getEffectiveAnnotation
    public AnnotationMirrorSet getEffectiveAnnotations() {
        AnnotationMirrorSet effectiveAnnotations;
        /* As a performance optimization I experimented with the following
        * version, which tries to avoid creating the erased type. In the end,
        * this did not produce a significant improvement, but could be tried
        * again.
              TypeKind k = getKind();
              if (k == TypeKind.DECLARED
                      || k == TypeKind.ARRAY
                      || k.isPrimitive()
                      || k == TypeKind.NULL
                      || k == TypeKind.VOID
                      || k == TypeKind.NONE) {
                  // Avoid the cost of calling `getErased()` when erasure has no effect.
                  effectiveAnnotations = this.getAnnotations();
              } else {*/
        effectiveAnnotations = getErased().getAnnotations();
        //        assert atypeFactory.qualHierarchy.getWidth() == effectiveAnnotations
        //                .size() : "Invalid number of effective annotations ("
        //                + effectiveAnnotations + "). Should be "
        //                + atypeFactory.qualHierarchy.getWidth() + " but is "
        //                + effectiveAnnotations.size() + ". Type: " + this;
        return effectiveAnnotations;
    }

    /**
     * Returns the primary annotation on this type whose class is {@code annoClass}. For {@link
     * AnnotatedTypeVariable}s and {@link AnnotatedWildcardType}s, {@code null} may be returned when
     * the upper bound may have an annotation with that class, so {@link
     * #getEffectiveAnnotation(Class)} should be called instead.
     *
     * @param annoClass annotation class
     * @return the annotation mirror whose class is {@code annoClass} or null
     */
    // typetools: getPrimaryAnnotation
    public @Nullable AnnotationMirror getAnnotation(Class<? extends Annotation> annoClass) {
        for (AnnotationMirror annoMirror : primaryAnnotations) {
            if (atypeFactory.areSameByClass(annoMirror, annoClass)) {
                return annoMirror;
            }
        }
        return null;
    }

    /**
     * Returns the primary annotations on this type whose annotation class name {@code annoName}.
     * For {@link AnnotatedTypeVariable}s and {@link AnnotatedWildcardType}s, {@code null} may be
     * returned when the upper bound may have an annotation with that class, so {@link
     * #getEffectiveAnnotation(Class)} should be called instead.
     *
     * @param annoName annotation class name
     * @return the annotation mirror whose class is named {@code annoName} or null
     */
    // typetools: getPrimaryAnnotation
    public @Nullable AnnotationMirror getAnnotation(String annoName) {
        for (AnnotationMirror annoMirror : primaryAnnotations) {
            if (AnnotationUtils.areSameByName(annoMirror, annoName)) {
                return annoMirror;
            }
        }
        return null;
    }

    /**
     * Returns the set of explicitly written annotations on this type that this checker recognizes
     * -- directly, or via an alias. An alias is replaced by its canonical form, since every caller
     * of this method has needed the canonical form to compare against, and none has needed to
     * recover which literal alias was written. This is useful to check the validity of annotations
     * explicitly present on a type, as flow inference might add annotations that were not
     * previously present. Note that since AnnotatedTypeMirror instances are created for type uses,
     * this method will return explicit annotations in type use locations but will not return
     * explicit annotations that had an impact on defaulting, such as an explicit annotation on a
     * class declaration. For example, given:
     *
     * <p>{@code @MyExplicitAnno class MyClass {}; MyClass myClassInstance; }
     *
     * <p>the result of calling {@code
     * atypeFactory.getAnnotatedType(variableTreeForMyClassInstance).getExplicitAnnotations()}
     *
     * <p>will not contain {@code @MyExplicitAnno}.
     *
     * @return the set of explicitly written annotations on this type that this checker recognizes,
     *     directly or via an alias; each in canonical form
     */
    public AnnotationMirrorSet getExplicitAnnotations() {
        // TODO JSR 308: The explicit type annotations should be always present
        AnnotationMirrorSet explicitAnnotations = new AnnotationMirrorSet();
        List<? extends AnnotationMirror> typeAnnotations =
                this.getUnderlyingType().getAnnotationMirrors();

        for (AnnotationMirror explicitAnno : typeAnnotations) {
            // explicitAnno comes from the underlying TypeMirror, not from addAnnotation, so it is
            // as written and may be an alias; asSupportedQualifier resolves that in one step,
            // rather than testing support and then discarding the resolved qualifier.
            AnnotationMirror supported = atypeFactory.asSupportedQualifier(explicitAnno);
            if (supported != null) {
                explicitAnnotations.add(supported);
            }
        }

        return explicitAnnotations;
    }

    /**
     * Returns true if this type has a primary annotation that is the same as {@code a}.
     *
     * <p>This method considers the annotation's values. If the type is {@code @A("s") @B(3)
     * Object}, then a call with {@code @A("t")} or {@code @A} will return false, whereas a call
     * with {@code @B(3)} will return true.
     *
     * <p>In contrast to {@link #hasAnnotationRelaxed(AnnotationMirror)} this method also compares
     * annotation values.
     *
     * @param a the annotation to check for
     * @return true iff this type has a primary annotation that is the same as {@code a}
     * @see #hasAnnotationRelaxed(AnnotationMirror)
     */
    // typetools: hasPrimaryAnnotation
    public boolean hasAnnotation(AnnotationMirror a) {
        return AnnotationUtils.containsSame(primaryAnnotations, a);
    }

    /**
     * Returns true if this type has a primary annotation that has the same annotation type as
     * {@code a}. This method does not consider an annotation's values.
     *
     * @param a the class of annotation to check for
     * @return true iff the type contains an annotation with the same type as the annotation given
     *     by {@code a}
     */
    public boolean hasAnnotation(Class<? extends Annotation> a) {
        return getAnnotation(a) != null;
    }

    /**
     * Returns the "effective" annotation on this type with the class {@code annoClass} or {@code
     * null} if this type does not have one.
     *
     * <p>An effective annotation is the annotation on the type itself, or on the upper/extends
     * bound of a type variable/wildcard (recursively, until a class type is reached).
     *
     * @param annoClass annotation class
     * @return the effective annotation with the same class as {@code annoClass}
     */
    public @Nullable AnnotationMirror getEffectiveAnnotation(
            Class<? extends Annotation> annoClass) {
        for (AnnotationMirror annoMirror : getEffectiveAnnotations()) {
            if (atypeFactory.areSameByClass(annoMirror, annoClass)) {
                return annoMirror;
            }
        }
        return null;
    }

    /**
     * A version of {@link #hasAnnotation(Class)} that considers annotations on the upper bound of
     * wildcards and type variables.
     */
    public boolean hasEffectiveAnnotation(Class<? extends Annotation> a) {
        return getEffectiveAnnotation(a) != null;
    }

    /**
     * A version of {@link #hasAnnotation(AnnotationMirror)} that considers annotations on the upper
     * bound of wildcards and type variables.
     */
    public boolean hasEffectiveAnnotation(AnnotationMirror a) {
        return AnnotationUtils.containsSame(getEffectiveAnnotations(), a);
    }

    /**
     * Returns true if this type contains the given annotation explicitly written at declaration.
     * This method considers the annotation's values. If the type is {@code @A("s") @B(3) Object}, a
     * call with {@code @A("t")} or {@code @A} will return false, whereas a call with {@code @B(3)}
     * will return true.
     *
     * <p>In contrast to {@link #hasExplicitAnnotationRelaxed(AnnotationMirror)} this method also
     * compares annotation values.
     *
     * <p>See the documentation for {@link #getExplicitAnnotations()} for details on which explicit
     * annotations are not included.
     *
     * @param a the annotation to check for
     * @return true iff the annotation {@code a} is explicitly written on the type
     * @see #hasExplicitAnnotationRelaxed(AnnotationMirror)
     * @see #getExplicitAnnotations()
     */
    public boolean hasExplicitAnnotation(AnnotationMirror a) {
        return AnnotationUtils.containsSame(getExplicitAnnotations(), a);
    }

    /**
     * Returns true if this type has a primary annotation that has the same annotation class as
     * {@code a}.
     *
     * <p>This method does not consider an annotation's values. If the type is {@code @A("s") @B(3)
     * Object}, then a call with {@code @A("t")}, {@code @A}, or {@code @B} will return true.
     *
     * @param a the annotation to check for
     * @return true iff the type has a primary annotation with the same type as {@code a}
     * @see #hasAnnotation(AnnotationMirror)
     */
    // typetools: hasPrimaryAnnotationRelaxed
    public boolean hasAnnotationRelaxed(AnnotationMirror a) {
        return AnnotationUtils.containsSameByName(primaryAnnotations, a);
    }

    /**
     * A version of {@link #hasAnnotationRelaxed(AnnotationMirror)} that considers annotations on
     * the upper bound of wildcards and type variables.
     */
    public boolean hasEffectiveAnnotationRelaxed(AnnotationMirror a) {
        return AnnotationUtils.containsSameByName(getEffectiveAnnotations(), a);
    }

    /**
     * A version of {@link #hasAnnotationRelaxed(AnnotationMirror)} that only considers annotations
     * that are explicitly written on the type.
     *
     * <p>See the documentation for {@link #getExplicitAnnotations()} for details on which explicit
     * annotations are not included.
     */
    public boolean hasExplicitAnnotationRelaxed(AnnotationMirror a) {
        return AnnotationUtils.containsSameByName(getExplicitAnnotations(), a);
    }

    /**
     * Returns true if this type contains an explicitly written annotation with the same annotation
     * type as a particular annotation. This method does not consider an annotation's values.
     *
     * <p>See the documentation for {@link #getExplicitAnnotations()} for details on which explicit
     * annotations are not included.
     *
     * @param a the class of annotation to check for
     * @return true iff the type contains an explicitly written annotation with the same type as the
     *     annotation given by {@code a}
     * @see #getExplicitAnnotations()
     */
    public boolean hasExplicitAnnotation(Class<? extends Annotation> a) {
        return AnnotationUtils.containsSameByClass(getExplicitAnnotations(), a);
    }

    /**
     * Adds the canonical version of {@code annotation} as a primary annotation of this type and, in
     * the case of {@link AnnotatedTypeVariable}s, {@link AnnotatedWildcardType}s, and {@link
     * AnnotatedIntersectionType}s, adds it to all bounds. (The canonical version is found via
     * {@link AnnotatedTypeFactory#asSupportedQualifier}.) If the canonical version of {@code
     * annotation} is not a supported qualifier, then no annotation is added. If this type already
     * has annotation in the same hierarchy as {@code annotation}, the behavior of this method is
     * undefined.
     *
     * <p>For an {@link AnnotatedUnionType}, also adds the annotation to every alternative that has
     * none in the same hierarchy.
     *
     * @param annotation the annotation to add
     */
    public void addAnnotation(AnnotationMirror annotation) {
        if (annotation == null) {
            throw new BugInCF("AnnotatedTypeMirror.addAnnotation: null argument.");
        }
        checkMutable();
        AnnotationMirror canonical = atypeFactory.asSupportedQualifier(annotation);
        if (canonical != null) {
            this.primaryAnnotations.add(canonical);
        }
    }

    /**
     * Adds an annotation to this type, removing any existing primary annotations from the same
     * qualifier hierarchy first.
     *
     * @param a the annotation to add
     */
    public void replaceAnnotation(AnnotationMirror a) {
        this.removeAnnotationInHierarchy(a);
        this.addAnnotation(a);
    }

    /**
     * Adds the canonical version of all {@code annotations} as primary annotations of this type
     * and, in the case of {@link AnnotatedTypeVariable}s, {@link AnnotatedWildcardType}s, and
     * {@link AnnotatedIntersectionType}s, adds them to all bounds. (The canonical version is found
     * via {@link AnnotatedTypeFactory#canonicalAnnotation}.) If the canonical version of an {@code
     * annotation} is not a supported qualifier, then that annotation is not add added. If this type
     * already has annotation in the same hierarchy as any of the {@code annotations}, the behavior
     * of this method is undefined.
     *
     * @param annotations the annotations to add
     */
    public void addAnnotations(Iterable<? extends AnnotationMirror> annotations) {
        for (AnnotationMirror a : annotations) {
            this.addAnnotation(a);
        }
    }

    /**
     * Adds multiple annotations to this type. An {@link AnnotationMirrorSet}-typed overload of
     * {@link #addAnnotations(Iterable)}: overload resolution prefers it for the many callers that
     * pass {@link #getAnnotationsField()} or {@link #getAnnotations()}, letting them iterate by
     * index rather than allocating an {@code Iterator}. Iterating an {@code AnnotationMirrorSet}
     * was the single largest source of {@code ArrayList$Itr} allocations in nullness-checking JFR
     * traces, and this method was its largest caller.
     *
     * @param annotations the annotations to add
     */
    public void addAnnotations(AnnotationMirrorSet annotations) {
        for (int i = 0, n = annotations.size(); i < n; ++i) {
            this.addAnnotation(annotations.get(i));
        }
    }

    /**
     * Adds only the annotations in {@code annotations} that the type does not already have a
     * primary annotation in the same hierarchy.
     *
     * <p>The canonical version of the {@code annotations} are added as primary annotations of this
     * type and, in the case of {@link AnnotatedTypeVariable}s, {@link AnnotatedWildcardType}s, and
     * {@link AnnotatedIntersectionType}s, adds them to all bounds. (The canonical version is found
     * via {@link AnnotatedTypeFactory#canonicalAnnotation}.) If the canonical version of an
     * annotation is not a supported qualifier, then that annotation is not add added.
     *
     * @param annotations the annotations to add
     */
    public void addMissingAnnotations(Iterable<? extends AnnotationMirror> annotations) {
        for (AnnotationMirror a : annotations) {
            addMissingAnnotation(a);
        }
    }

    /**
     * Adds only the annotations in {@code annotations} for which the type does not already have a
     * primary annotation in the same hierarchy. An {@link AnnotationMirrorSet}-typed overload of
     * {@link #addMissingAnnotations(Iterable)} that iterates by index instead of allocating an
     * {@code Iterator}.
     *
     * @param annotations the annotations to add
     */
    public void addMissingAnnotations(AnnotationMirrorSet annotations) {
        for (int i = 0, n = annotations.size(); i < n; ++i) {
            addMissingAnnotation(annotations.get(i));
        }
    }

    /**
     * Add {@code annotation} if the type does not already have a primary annotation in the same
     * hierarchy.
     *
     * <p>The canonical version of the {@code annotation} is added as a primary annotation of this
     * type and (in the case of {@link AnnotatedTypeVariable}s, {@link AnnotatedWildcardType}s, and
     * {@link AnnotatedIntersectionType}s) added to all bounds. (The canonical version is found via
     * {@link AnnotatedTypeFactory#canonicalAnnotation}.) If the canonical version of an {@code
     * annotation} is not a supported qualifier, then that annotation is not add added.
     *
     * @param annotation the annotations to add
     */
    public void addMissingAnnotation(AnnotationMirror annotation) {
        if (!this.hasAnnotationInHierarchy(annotation)) {
            this.addAnnotation(annotation);
        }
    }

    /**
     * Adds multiple annotations to this type, removing any existing primary annotations from the
     * same qualifier hierarchy first.
     *
     * @param replAnnos the annotations to replace
     */
    public void replaceAnnotations(Iterable<? extends AnnotationMirror> replAnnos) {
        for (AnnotationMirror a : replAnnos) {
            this.replaceAnnotation(a);
        }
    }

    /**
     * Adds multiple annotations to this type, removing any existing primary annotations from the
     * same qualifier hierarchy first. An {@link AnnotationMirrorSet}-typed overload of {@link
     * #replaceAnnotations(Iterable)} that iterates by index instead of allocating an {@code
     * Iterator}.
     *
     * @param replAnnos the annotations to replace
     */
    public void replaceAnnotations(AnnotationMirrorSet replAnnos) {
        for (int i = 0, n = replAnnos.size(); i < n; ++i) {
            this.replaceAnnotation(replAnnos.get(i));
        }
    }

    /**
     * Removes a primary annotation from the type.
     *
     * @param a the annotation to remove
     * @return true if the annotation was removed, false if the type's annotations were unchanged
     */
    // typetools removePrimaryAnnotation
    public boolean removeAnnotation(AnnotationMirror a) {
        checkMutable();
        AnnotationMirror anno = AnnotationUtils.getSame(primaryAnnotations, a);
        if (anno != null) {
            return primaryAnnotations.remove(anno);
        }
        return false;
    }

    /**
     * Removes a primary annotation of the given class from the type.
     *
     * @param a the class of the annotation to remove
     * @return true if the annotation was removed, false if the type's annotations were unchanged
     */
    // typetools: removePrimaryAnnotationByClass
    public boolean removeAnnotationByClass(Class<? extends Annotation> a) {
        AnnotationMirror anno = atypeFactory.getAnnotationByClass(primaryAnnotations, a);
        if (anno != null) {
            return this.removeAnnotation(anno);
        }
        return false;
    }

    /**
     * Remove any primary annotation that is in the same qualifier hierarchy as the parameter.
     *
     * @param a an annotation from the same qualifier hierarchy
     * @return if an annotation was removed
     */
    // typetools removePrimaryAnnotationInHierarchy
    public boolean removeAnnotationInHierarchy(AnnotationMirror a) {
        AnnotationMirror prev = this.getAnnotationInHierarchy(a);
        if (prev != null) {
            return this.removeAnnotation(prev);
        }
        return false;
    }

    /**
     * Removes multiple primary annotations from the type.
     *
     * @param annotations the annotations to remove
     * @return true if at least one annotation was removed, false if the type's annotations were
     *     unchanged
     */
    // typetools: removePrimaryAnnotations
    public boolean removeAnnotations(Iterable<? extends AnnotationMirror> annotations) {
        boolean changed = false;
        for (AnnotationMirror a : annotations) {
            changed |= this.removeAnnotation(a);
        }
        return changed;
    }

    /**
     * Removes all primary annotations on this type and, in the case of {@link
     * AnnotatedTypeVariable}s, {@link AnnotatedWildcardType}s, and {@link
     * AnnotatedIntersectionType}s, clears all bounds too, matching {@link #addAnnotation} and
     * {@link #removeAnnotation}, which already propagate to bounds for those three kinds. For an
     * {@link AnnotatedUnionType}, clears all alternatives.
     */
    // typetools: clearPrimaryAnnotations
    public void clearAnnotations() {
        checkMutable();
        primaryAnnotations.clear();
    }

    /**
     * Throws {@link BugInCF} if this type is {@linkplain #freeze() frozen}. Called by the primary
     * annotation mutators before they change anything, so that a frozen (shared) type cannot be
     * corrupted in place. Callers that need to change a frozen type must {@link #deepCopy()} it
     * first and mutate the copy.
     */
    protected final void checkMutable() {
        if (frozen) {
            throw new BugInCF(
                    "Attempted to mutate a frozen AnnotatedTypeMirror with underlying type %s."
                            + " Call deepCopy() before mutating a type obtained from a cache.",
                    underlyingType);
        }
    }

    /**
     * Returns true if this type has been {@linkplain #freeze() frozen}.
     *
     * @return true if this type is frozen
     */
    public final boolean isFrozen() {
        return frozen;
    }

    /**
     * Freezes this type and every type reachable from it that has already been initialized, making
     * them effectively immutable: subsequent attempts to change their primary annotations throw
     * {@link BugInCF}. Idempotent.
     *
     * <p>This does <em>not</em> force lazy initialization of uninitialized components
     * (type-variable and wildcard bounds, type arguments, etc.); doing so would be expensive and is
     * unnecessary. Instead, the lazy getters freeze any component they create while this type is
     * frozen, so the reachable graph stays fully frozen without eagerly materializing it.
     *
     * <p>Cycles (for example a recursive type variable whose bound refers back to itself) terminate
     * because {@link #frozen} is set before {@link #freezeComponents()} recurses: a re-entry on a
     * type already being frozen returns immediately.
     */
    public final void freeze() {
        if (frozen) {
            return;
        }
        frozen = true;
        // Reject any further direct mutation of the annotation set, including via
        // getAnnotationsField() and the AnnotatedDeclaredTypeNoHierarchy.addAnnotation bypass.
        primaryAnnotations.makeUnmodifiable();
        freezeComponents();
    }

    /**
     * Freezes the already-initialized structural components of this type (bounds, type arguments,
     * component types, etc.). Overridden by each composite subclass; the base implementation has no
     * components to freeze. Only components that have already been initialized are frozen; lazy
     * getters take care of components created later (see {@link #freeze()}).
     */
    void freezeComponents() {
        // No components in the base class.
    }

    /**
     * If this type is frozen, freezes {@code component} (when non-null). Used by lazy getters to
     * keep the reachable graph frozen when a component is materialized after this type was frozen.
     *
     * @param component a structural component of this type, or null
     */
    final void freezeLazyComponent(@Nullable AnnotatedTypeMirror component) {
        if (frozen && component != null) {
            component.freeze();
        }
    }

    /**
     * If this type is frozen, freezes each element of {@code components} (when non-null). Used by
     * lazy getters to keep the reachable graph frozen when components are materialized after this
     * type was frozen.
     *
     * @param components structural components of this type, or null
     */
    final void freezeLazyComponents(@Nullable List<? extends AnnotatedTypeMirror> components) {
        if (frozen && components != null) {
            for (int i = 0, n = components.size(); i < n; ++i) {
                components.get(i).freeze();
            }
        }
    }

    /**
     * Returns a string representation of this type, using the type factory's {@link
     * AnnotatedTypeFormatter}. Whether details such as invisible qualifiers appear depends on that
     * formatter's configuration.
     *
     * @return a string representation of this type
     */
    @SideEffectFree
    @Override
    public final String toString() {
        return atypeFactory.getAnnotatedTypeFormatter().format(this);
    }

    /**
     * Returns a possibly-verbose string representation of this type. Verbose printing shows details
     * that {@link #toString()} might omit, such as invisible qualifiers and the bounds of type
     * variables and wildcards; it never omits a detail that {@link #toString()} shows. Therefore,
     * {@code toString(false)} returns the same string as {@code toString()}: {@code verbose} asks
     * for optional extra detail on top of {@link #toString()}'s output, not for a specific level of
     * detail in its own right, so there is no argument that requests less detail than {@link
     * #toString()} already provides.
     *
     * @param verbose if true, print details that {@link #toString()} might omit
     * @return a possibly-verbose string representation of this type
     */
    @SideEffectFree
    public final String toString(boolean verbose) {
        return atypeFactory.getAnnotatedTypeFormatter().format(this, verbose);
    }

    /**
     * Returns the erasure type of this type, according to JLS specifications.
     *
     * @see <a
     *     href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.6">https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.6</a>
     * @return the erasure of this AnnotatedTypeMirror, this is always a copy even if the erasure
     *     and the original type are equivalent
     */
    public AnnotatedTypeMirror getErased() {
        return deepCopy();
    }

    /**
     * Returns a deep copy of this type. A deep copy implies that each component type is copied
     * recursively and the returned type refers to those copies in its component locations.
     *
     * <p>Note: deepCopy provides two important properties in the returned copy:
     *
     * <ol>
     *   <li>Structure preservation -- The exact structure of the original AnnotatedTypeMirror is
     *       preserved in the copy including all component types.
     *   <li>Annotation preservation -- All of the annotations from the original AnnotatedTypeMirror
     *       and its components have been copied to the new type.
     * </ol>
     *
     * If copyAnnotations is set to false, the second property, Annotation preservation, is removed.
     * This is useful for cases in which the user may want to copy the structure of a type exactly
     * but NOT its annotations.
     *
     * @return a deep copy
     */
    public abstract AnnotatedTypeMirror deepCopy(boolean copyAnnotations);

    /**
     * Returns a deep copy of this type with annotations.
     *
     * <p>Each subclass implements this method with the subclass return type. The method body must
     * always be a call to deepCopy(true).
     *
     * @return a deep copy of this type with annotations
     * @see #deepCopy(boolean)
     */
    @Override
    public abstract AnnotatedTypeMirror deepCopy();

    /**
     * Returns a shallow copy of this type. A shallow copy implies that each component type in the
     * output copy refers to the same object as the object being copied.
     *
     * @param copyAnnotations true if copy should have annotations, i.e., field {@code annotations}
     *     should be copied
     * @return a shallow copy of this type
     */
    public abstract AnnotatedTypeMirror shallowCopy(boolean copyAnnotations);

    /**
     * Returns a shallow copy of this type with annotations.
     *
     * <p>Each subclass implements this method with the subclass return type. The method body must
     * always be a call to shallowCopy(true).
     *
     * @see #shallowCopy(boolean)
     * @return a shallow copy of this type with annotations
     */
    public abstract AnnotatedTypeMirror shallowCopy();

    /**
     * Whether this type contains any captured type variables.
     *
     * @return whether this type contains any captured type variables
     */
    public boolean containsCapturedTypes() {
        return atypeFactory.containsCapturedTypes(this);
    }

    /**
     * Create an {@link AnnotatedDeclaredType} with the underlying type of {@link Object}. It
     * includes any annotations placed by {@link AnnotatedTypeFactory#fromElement(Element)}.
     *
     * @param atypeFactory type factory to use
     * @return AnnotatedDeclaredType for Object
     */
    protected static AnnotatedDeclaredType createTypeOfObject(AnnotatedTypeFactory atypeFactory) {
        AnnotatedDeclaredType objectType =
                atypeFactory.fromElement(
                        atypeFactory.elements.getTypeElement(Object.class.getCanonicalName()));
        objectType.declaration = false;
        return objectType;
    }

    /**
     * Create an {@link AnnotatedDeclaredType} with the underlying type of {@code java.lang.Record}.
     * It includes any annotations placed by {@link AnnotatedTypeFactory#fromElement(Element)}.
     *
     * @param atypeFactory type factory to use
     * @return AnnotatedDeclaredType for Record
     */
    protected static AnnotatedDeclaredType createTypeOfRecord(AnnotatedTypeFactory atypeFactory) {
        AnnotatedDeclaredType recordType =
                atypeFactory.fromElement(atypeFactory.elements.getTypeElement("java.lang.Record"));
        recordType.declaration = false;
        return recordType;
    }

    /**
     * Returns a hash for the {@code underlyingType}. This method saves the result in a field so
     * that it is not recomputed each time.
     *
     * <p>For {@link TypeKind}s whose {@link TypeMirror#equals} contract is effectively identity
     * (primitives, void, none, null, package), this method avoids the toString-based hash entirely
     * and uses the kind's ordinal. This is safe because types of those kinds are canonicalized by
     * javac and cannot be structurally equal without being reference-equal.
     *
     * @return a hash for the underlying type that is consistent with {@link TypeMirror#equals}
     */
    protected int getUnderlyingTypeHashCode() {
        if (underlyingTypeHashCode == -1) {
            underlyingTypeHashCode = computeUnderlyingTypeHashCode();
        }
        return underlyingTypeHashCode;
    }

    /**
     * Computes the underlying-type hash. See {@link #getUnderlyingTypeHashCode}.
     *
     * @return the underlying-type hash
     */
    private int computeUnderlyingTypeHashCode() {
        switch (underlyingType.getKind()) {
            case BOOLEAN:
            case BYTE:
            case SHORT:
            case INT:
            case LONG:
            case CHAR:
            case FLOAT:
            case DOUBLE:
            case VOID:
            case NONE:
            case NULL:
            case PACKAGE:
                // Ordinal is in the range [0, 20], shift it out of the -1 collision zone.
                @SuppressWarnings("EnumOrdinal")
                int ord = underlyingType.getKind().ordinal() + 1;
                return ord;
            default:
                int h = underlyingType.hashCode();
                // Guard against the theoretical case where underlyingType.hashCode() returns -1,
                // which would collide with the uninitialized sentinel and force recomputation
                // on every call.
                return h == -1 ? 0 : h;
        }
    }

    /** Represents a declared type (whether class or interface). */
    public static class AnnotatedDeclaredType extends AnnotatedTypeMirror {

        /** Parametrized Type Arguments. */
        protected @MonotonicNonNull List<AnnotatedTypeMirror> typeArgs;

        /**
         * True if the type was initially raw, i.e. the user did not provide the type arguments.
         * typeArgs will contain inferred type arguments, which might be too conservative at the
         * moment.
         *
         * <p>Ideally, the field would be final. However, when we determine the supertype of a raw
         * type, we need to set isUnderlyingTypeRaw for the supertype.
         */
        private boolean isUnderlyingTypeRaw;

        /** The enclosing type. May be null. May be changed. */
        protected @Nullable AnnotatedDeclaredType enclosingType;

        /** True if this represents a declaration, rather than a use, of a type. */
        private boolean declaration;

        /**
         * Constructor for this type. The result contains no annotations.
         *
         * @param type underlying kind of this type
         * @param atypeFactory the AnnotatedTypeFactory used to create this type
         */
        private AnnotatedDeclaredType(
                DeclaredType type, AnnotatedTypeFactory atypeFactory, boolean declaration) {
            super(type, atypeFactory);
            TypeElement typeelem = (TypeElement) type.asElement();
            DeclaredType declty = (DeclaredType) typeelem.asType();
            isUnderlyingTypeRaw =
                    !declty.getTypeArguments().isEmpty() && type.getTypeArguments().isEmpty();

            // For an inner class instance creation such as `t.new Inner()`, the enclosing type can
            // be a type variable or an intersection type.
            TypeMirror encl =
                    TypesUtils.enclosingTypeAsDeclaringClass(
                            type.getEnclosingType(), typeelem, atypeFactory.getProcessingEnv());
            if (encl.getKind() == TypeKind.DECLARED) {
                this.enclosingType =
                        (AnnotatedDeclaredType) createType(encl, atypeFactory, declaration);
            } else if (encl.getKind() == TypeKind.NONE) {
                this.enclosingType = null;
            } else {
                throw new BugInCF(
                        "AnnotatedDeclaredType: unsupported enclosing type: "
                                + type.getEnclosingType()
                                + " ("
                                + encl.getKind()
                                + ")");
            }

            this.declaration = declaration;
        }

        @Override
        public TypeKind getKind() {
            return TypeKind.DECLARED;
        }

        @Override
        public boolean isDeclaration() {
            return declaration;
        }

        @Override
        public AnnotatedDeclaredType deepCopy(boolean copyAnnotations) {
            return (AnnotatedDeclaredType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedDeclaredType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedDeclaredType asUse() {
            if (!this.isDeclaration()) {
                return this;
            }
            AnnotatedDeclaredType result = this.shallowCopy(true);
            result.declaration = false;
            if (this.enclosingType != null) {
                result.enclosingType = this.enclosingType.asUse();
            }
            // setTypeArguments calls asUse on all the new type arguments.
            result.setTypeArguments(typeArgs);

            // If "this" is a type declaration with a type variable that references itself, e.g.
            // MyClass<T extends List<T>>, then the type variable is a declaration, i.e. the first
            // T, but the reference to the type variable is a use, i.e. the second T.  When "this"
            // is converted to a use, then both type variables are uses and should be the same
            // object; a reference with a primary annotation, as @Nullable T, is a qualified copy
            // with that annotation instead, which shares the components of the type variable.
            // The code below does this.
            List<AnnotatedTypeMirror> resultTypeArgs = result.getTypeArguments();
            Map<TypeVariable, AnnotatedTypeMirror> mapping = new HashMap<>(resultTypeArgs.size());
            for (AnnotatedTypeMirror typeArg : resultTypeArgs) {
                AnnotatedTypeVariable typeVar = (AnnotatedTypeVariable) typeArg;
                mapping.put(typeVar.getUnderlyingType(), typeVar);
            }
            atypeFactory
                    .getTypeVarSubstitutor()
                    .substituteInBoundsWithoutCopyingTypeArguments(mapping, resultTypeArgs);

            return result;
        }

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitDeclared(this, p);
        }

        /**
         * Sets the type arguments on this type.
         *
         * @param ts a list of type arguments to be captured by this method
         */
        public void setTypeArguments(List<? extends AnnotatedTypeMirror> ts) {
            if (ts == null || ts.isEmpty()) {
                typeArgs = Collections.emptyList();
            } else if (isDeclaration()) {
                for (AnnotatedTypeMirror typeArg : ts) {
                    if (typeArg.getKind() != TypeKind.TYPEVAR) {
                        throw new BugInCF(
                                "Type declaration must have type variables as type arguments. Found %s",
                                typeArg);
                    }
                    if (!typeArg.isDeclaration()) {
                        throw new BugInCF(
                                "Type declarations must have type variables that are declarations. Found %s",
                                typeArg);
                    }
                }
                typeArgs = Collections.unmodifiableList(ts);
            } else {
                List<AnnotatedTypeMirror> uses =
                        CollectionsPlume.mapList(AnnotatedTypeMirror::asUse, ts);
                typeArgs = Collections.unmodifiableList(uses);
            }
        }

        /**
         * Returns the type arguments for this type.
         *
         * @return the type arguments for this type
         */
        public List<AnnotatedTypeMirror> getTypeArguments() {
            if (typeArgs != null) {
                return typeArgs;
            }

            DeclaredType t = getUnderlyingType();
            List<? extends TypeMirror> javaTypeArgs = t.getTypeArguments();
            typeArgs = new ArrayList<>(javaTypeArgs.size());
            // TODO: make typeArgs immutable. Optimize for empty set.
            if (isUnderlyingTypeRaw()) {
                TypeElement typeElement = (TypeElement) atypeFactory.types.asElement(t);
                Map<TypeVariable, AnnotatedTypeMirror> typeParameterToWildcard = new HashMap<>();
                for (TypeParameterElement typeParameterEle : typeElement.getTypeParameters()) {
                    TypeVariable typeParameterVar = (TypeVariable) typeParameterEle.asType();
                    TypeMirror wildcard =
                            BoundsInitializer.getUpperBoundAsWildcard(
                                    typeParameterVar, atypeFactory.types);
                    AnnotatedWildcardType atmWild =
                            (AnnotatedWildcardType)
                                    AnnotatedTypeMirror.createType(wildcard, atypeFactory, false);
                    atmWild.setTypeArgOfRawType();
                    BoundsInitializer.initializeBounds(atmWild);
                    typeArgs.add(atmWild);
                    typeParameterToWildcard.put(typeParameterVar, atmWild);
                }
                atypeFactory
                        .getTypeVarSubstitutor()
                        .substituteInBoundsWithoutCopyingTypeArguments(
                                typeParameterToWildcard, typeArgs);
            } else if (isDeclaration()) {
                for (TypeMirror javaTypeArg : javaTypeArgs) {
                    AnnotatedTypeMirror typeArg =
                            AnnotatedTypeMirror.createType(javaTypeArg, atypeFactory, true);
                    if (!(typeArg instanceof AnnotatedTypeVariable)) {
                        throw new BugInCF(
                                "Type argument %s of declaration %s has kind %s, not TYPEVAR.",
                                javaTypeArg, t, javaTypeArg.getKind());
                    }
                    typeArgs.add(typeArg);
                }
            } else {
                // Lazily resolve typeParameters; only needed if a wildcard type argument is
                // encountered. Avoids unnecessary asElement/getTypeParameters calls for the common
                // case of non-wildcard type arguments.
                List<? extends TypeParameterElement> typeParameters = null;
                int i = 0;
                for (TypeMirror javaTypeArg : javaTypeArgs) {
                    AnnotatedTypeMirror typeArg =
                            AnnotatedTypeMirror.createType(javaTypeArg, atypeFactory, false);
                    if (typeArg.getKind() == TypeKind.WILDCARD) {
                        if (typeParameters == null) {
                            typeParameters =
                                    ((TypeElement) atypeFactory.types.asElement(t))
                                            .getTypeParameters();
                        }
                        AnnotatedWildcardType wildcardType = (AnnotatedWildcardType) typeArg;
                        wildcardType.setTypeVariable(typeParameters.get(i));
                    }
                    typeArgs.add(typeArg);
                    ++i;
                }
            }
            freezeLazyComponents(typeArgs);
            return typeArgs;
        }

        @Override
        void freezeComponents() {
            if (enclosingType != null) {
                enclosingType.freeze();
            }
            if (typeArgs != null) {
                for (int i = 0, n = typeArgs.size(); i < n; ++i) {
                    typeArgs.get(i).freeze();
                }
            }
        }

        /**
         * Returns true if the underlying type is raw. The receiver of this method is not raw,
         * however; its annotated type arguments have been inferred.
         *
         * @return true iff the type was raw
         */
        public boolean isUnderlyingTypeRaw() {
            return isUnderlyingTypeRaw;
        }

        /**
         * Set the isUnderlyingTypeRaw flag to true. This should only be necessary when determining
         * the supertypes of a raw type.
         */
        protected void setIsUnderlyingTypeRaw() {
            this.isUnderlyingTypeRaw = true;
        }

        @Override
        public DeclaredType getUnderlyingType() {
            return (DeclaredType) underlyingType;
        }

        @Override
        public List<AnnotatedDeclaredType> directSupertypes() {
            return atypeFactory.getDirectSupertypes(this);
        }

        @Override
        public AnnotatedDeclaredType shallowCopy() {
            return shallowCopy(true);
        }

        @Override
        public AnnotatedDeclaredType shallowCopy(boolean copyAnnotations) {
            AnnotatedDeclaredType type =
                    new AnnotatedDeclaredType(getUnderlyingType(), atypeFactory, declaration);
            if (copyAnnotations) {
                type.addAnnotations(this.getAnnotationsField());
            }
            type.setEnclosingType(getEnclosingType());
            type.setTypeArguments(getTypeArguments());
            return type;
        }

        /**
         * Returns the declared type with its type arguments removed. This also replaces the
         * underlying type with its erasure.
         *
         * @return a fresh copy of the declared type with no type arguments
         */
        @Override
        public AnnotatedDeclaredType getErased() {
            AnnotatedDeclaredType erased =
                    (AnnotatedDeclaredType)
                            AnnotatedTypeMirror.createType(
                                    atypeFactory.types.erasure(underlyingType),
                                    atypeFactory,
                                    false);
            erased.addAnnotations(this.getAnnotationsField());
            AnnotatedDeclaredType erasedEnclosing = erased.getEnclosingType();
            AnnotatedDeclaredType thisEnclosing = this.getEnclosingType();
            // The enclosing types of this type need not be those of its underlying type: for an
            // anonymous class `outer.new Inner() {}`, the enclosing type is the type of `outer`
            // (see AnnotatedTypeFactory#getConstructorReceiverType), but javac's is the class
            // that lexically encloses the anonymous class. Copy annotations only while both
            // chains are at the same class.
            while (erasedEnclosing != null
                    && thisEnclosing != null
                    && erasedEnclosing
                            .getUnderlyingType()
                            .asElement()
                            .equals(thisEnclosing.getUnderlyingType().asElement())) {
                erasedEnclosing.addAnnotations(thisEnclosing.getAnnotationsField());
                erasedEnclosing = erasedEnclosing.getEnclosingType();
                thisEnclosing = thisEnclosing.getEnclosingType();
            }
            return erased;
        }

        /**
         * Sets the enclosing type.
         *
         * @param enclosingType the new enclosing type
         */
        public void setEnclosingType(@Nullable AnnotatedDeclaredType enclosingType) {
            this.enclosingType = enclosingType;
        }

        /**
         * Returns the enclosing type, as in the type of {@code A} in the type {@code A.B}. May
         * return null.
         *
         * @return enclosingType the enclosing type, or null if this is a top-level type
         */
        public @Nullable AnnotatedDeclaredType getEnclosingType() {
            return enclosingType;
        }

        /**
         * Returns all the primary annotations, even those that are not qualifiers in this type
         * system, on {@code e}.
         *
         * @param e an element
         * @param declaredType the type of the element
         * @param annotatedTypeFactory a type factory
         * @return all the primary annotations, even those that are not qualifiers in this type
         *     system, on {@code e}
         */
        // typetools: getPrimaryAnnotationsFromElement
        public static AnnotationMirrorSet getAnnotationsFromElement(
                Element e, DeclaredType declaredType, AnnotatedTypeFactory annotatedTypeFactory) {
            AnnotatedTypeMirror atm =
                    new AnnotatedDeclaredTypeNoHierarchy(declaredType, annotatedTypeFactory);
            ElementAnnotationApplier.apply(atm, e, annotatedTypeFactory);

            return atm.getAnnotations();
        }
    }

    /**
     * This is a subclass of {@link AnnotatedDeclaredType} that adds annotations even if they are
     * not supported by the type system.
     */
    private static class AnnotatedDeclaredTypeNoHierarchy extends AnnotatedDeclaredType {

        /**
         * Constructor for this type. The result contains no annotations.
         *
         * @param type underlying kind of this type
         * @param atypeFactory the AnnotatedTypeFactory used to create this type
         */
        private AnnotatedDeclaredTypeNoHierarchy(
                DeclaredType type, AnnotatedTypeFactory atypeFactory) {
            super(type, atypeFactory, false);
        }

        @Override
        public void addAnnotation(AnnotationMirror annotation) {
            primaryAnnotations.add(annotation);
        }
    }

    /**
     * Represents a type of an executable. An executable is a method, constructor, or initializer.
     */
    public static class AnnotatedExecutableType extends AnnotatedTypeMirror {

        /** The element of the method. */
        /*package-private*/ @MonotonicNonNull ExecutableElement element;

        /**
         * Creates an {@link AnnotatedExecutableType}.
         *
         * @param type the Java type
         * @param factory the factory
         */
        private AnnotatedExecutableType(ExecutableType type, AnnotatedTypeFactory factory) {
            super(type, factory);
        }

        @Override
        public TypeKind getKind() {
            return TypeKind.EXECUTABLE;
        }

        /** The parameter types; an unmodifiable list. */
        /*package-private*/ @MonotonicNonNull List<AnnotatedTypeMirror> paramTypes = null;

        /** Whether {@link #paramTypes} has been computed. */
        private boolean paramTypesComputed = false;

        /**
         * The receiver type of this executable type; null for static methods and constructors of
         * top-level classes.
         */
        /*package-private*/ @Nullable AnnotatedDeclaredType receiverType;

        /**
         * The varargs type is the last element of {@link #paramTypes} if the method or constructor
         * accepts a variable number of arguments and the {@link #paramTypes} has not been expanded
         * yet. This type needs to be stored in the field to avoid being affected by calling {@link
         * AnnotatedTypes#adaptParameters(AnnotatedTypeFactory,
         * AnnotatedTypeMirror.AnnotatedExecutableType, List, com.sun.source.tree.Tree)}.
         */
        private @MonotonicNonNull AnnotatedArrayType varargType = null;

        /** Whether {@link #receiverType} has been computed. */
        private boolean receiverTypeComputed = false;

        /** The return type. */
        /*package-private*/ @MonotonicNonNull AnnotatedTypeMirror returnType;

        /** Whether {@link #returnType} has been computed. */
        private boolean returnTypeComputed = false;

        /** The thrown types; an unmodifiable list. */
        /*package-private*/ @MonotonicNonNull List<AnnotatedTypeMirror> thrownTypes;

        /** Whether {@link #thrownTypes} has been computed. */
        private boolean thrownTypesComputed = false;

        /** The type variables; an unmodifiable list. */
        /*package-private*/ @MonotonicNonNull List<AnnotatedTypeVariable> typeVarTypes;

        /** Whether {@link #typeVarTypes} has been computed. */
        private boolean typeVarTypesComputed = false;

        /**
         * Returns true if this type represents a varargs method.
         *
         * @return true if this type represents a varargs method
         */
        public boolean isVarargs() {
            return this.element.isVarArgs();
        }

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitExecutable(this, p);
        }

        @Override
        public ExecutableType getUnderlyingType() {
            return (ExecutableType) this.underlyingType;
        }

        /**
         * It never makes sense to add annotations to an executable type. Instead, they should be
         * added to the appropriate component.
         *
         * @deprecated add to the appropriate component
         */
        @Deprecated // not for removal
        @Override
        public void addAnnotation(AnnotationMirror annotation) {
            assert false : "AnnotatedExecutableType.addAnnotation should never be called";
        }

        /**
         * Sets the parameter types of this executable type, excluding the receiver.If paramTypes
         * has been computed and this type is a varargs method, computes and store {@link
         * #varargType} before calling this method, @see {@link #varargType}
         *
         * @param params an unmodifiable list of parameter types to be captured by this method,
         *     excluding the receiver
         */
        /*package-private*/ void setParameterTypes(List<AnnotatedTypeMirror> params) {
            if (paramTypesComputed && isVarargs() && varargType == null) {
                throw new BugInCF("Set vararg type before resetting parameter types");
            }
            paramTypes = params;
            paramTypesComputed = true;
        }

        /**
         * Returns the parameter types of this executable type, excluding the receiver.
         *
         * @return the parameter types of this executable type, excluding the receiver
         */
        public List<AnnotatedTypeMirror> getParameterTypes() {
            if (!paramTypesComputed) {
                assert paramTypes == null;
                List<? extends TypeMirror> underlyingParameterTypes =
                        ((ExecutableType) underlyingType).getParameterTypes();
                if (underlyingParameterTypes.isEmpty()) {
                    setParameterTypes(Collections.emptyList());
                } else {
                    List<AnnotatedTypeMirror> newParamTypes =
                            new ArrayList<>(underlyingParameterTypes.size());
                    for (TypeMirror t : underlyingParameterTypes) {
                        if (t.getKind() == TypeKind.ERROR) {
                            // Maybe the input is uncompilable, or maybe the type is not completed
                            // yet (see Issue #244).
                            throw new ErrorTypeKindException(
                                    "Problem with parameter type of %s.%s: %s [%s %s]",
                                    element,
                                    element.getEnclosingElement(),
                                    t,
                                    t.getKind(),
                                    t.getClass());
                        }
                        newParamTypes.add(createType(t, atypeFactory, false));
                    }
                    setParameterTypes(Collections.unmodifiableList(newParamTypes));
                }
                freezeLazyComponents(paramTypes);
            }
            // No need to copy or wrap; it is an unmodifiable list.
            return paramTypes;
        }

        /**
         * Sets the vararg type of this executable type.
         *
         * @param varargType the vararg type of this executable type
         */
        /*package-private*/ void setVarargType(@NonNull AnnotatedArrayType varargType) {
            this.varargType = varargType;
        }

        /**
         * Computes the vararg type of this executable type and stores it in {@link #varargType}.
         *
         * <p>This method computes {@link #varargType} using the {@link #paramTypes} of this
         * executable type. To use the {@link #paramTypes} from different executable type, use
         * {@link #computeVarargType(AnnotatedTypeMirror.AnnotatedExecutableType)}.
         */
        /*package-private*/ void computeVarargType() {
            computeVarargType(paramTypes);
        }

        /**
         * Computes the vararg type using the passed executable type and stores it in this {@link
         * #varargType}.
         *
         * @param annotatedExecutableType an AnnotatedExecutableType
         */
        /*package-private*/ void computeVarargType(
                AnnotatedExecutableType annotatedExecutableType) {
            computeVarargType(annotatedExecutableType.getParameterTypes());
        }

        /**
         * Helper function for {@link #computeVarargType()} and {@link
         * #computeVarargType(AnnotatedTypeMirror.AnnotatedExecutableType)}.
         *
         * @param paramTypes the parameter types to determine the vararg type
         */
        private void computeVarargType(List<AnnotatedTypeMirror> paramTypes) {
            if (!isVarargs()) {
                return;
            }
            varargType = (AnnotatedArrayType) paramTypes.get(paramTypes.size() - 1);
        }

        /**
         * Returns the vararg type of this executable type.
         *
         * @return the vararg type of this executable type
         */
        public @Nullable AnnotatedArrayType getVarargType() {
            return varargType;
        }

        /**
         * Sets the return type of this executable type.
         *
         * @param returnType the new return type
         */
        /*package-private*/ void setReturnType(AnnotatedTypeMirror returnType) {
            this.returnType = returnType;
            returnTypeComputed = true;
        }

        /**
         * The return type of a method or constructor. For constructors, the return type is not
         * VOID, but the type of the enclosing class.
         *
         * @return the return type of this executable type
         */
        public AnnotatedTypeMirror getReturnType() {
            if (!returnTypeComputed) {
                assert returnType == null : "returnType = " + returnType;
                if (element != null && ((ExecutableType) underlyingType).getReturnType() != null) {
                    TypeMirror aret = ((ExecutableType) underlyingType).getReturnType();
                    if (aret.getKind() == TypeKind.ERROR) {
                        // Maybe the input is uncompilable, or maybe the type is not completed yet
                        // (see Issue #244).
                        throw new ErrorTypeKindException(
                                "Problem with return type of %s.%s: %s [%s %s]",
                                element,
                                element.getEnclosingElement(),
                                aret,
                                aret.getKind(),
                                aret.getClass());
                    }
                    if (((MethodSymbol) element).isConstructor()) {
                        // For constructors, the underlying return type is void.
                        // Take the type of the enclosing class instead.
                        aret = element.getEnclosingElement().asType();
                        if (aret.getKind() == TypeKind.ERROR) {
                            throw new ErrorTypeKindException(
                                    "Input is not compilable; problem with constructor %s return type: %s [%s %s]"
                                            + " (enclosing element = %s [%s])",
                                    element,
                                    aret,
                                    aret.getKind(),
                                    aret.getClass(),
                                    element.getEnclosingElement(),
                                    element.getEnclosingElement().getClass());
                        }
                    }
                    returnType = createType(aret, atypeFactory, false);
                }
                returnTypeComputed = true;
                freezeLazyComponent(returnType);
            }
            return returnType;
        }

        /**
         * Sets the receiver type on this executable type.
         *
         * @param receiverType the receiver type
         */
        public void setReceiverType(@Nullable AnnotatedDeclaredType receiverType) {
            this.receiverType = receiverType;
            receiverTypeComputed = true;
        }

        /**
         * Returns the receiver type of this executable type; null for static methods and
         * constructors of top-level classes.
         *
         * @return the receiver type of this executable type; null for static methods and
         *     constructors of top-level classes
         */
        public @Nullable AnnotatedDeclaredType getReceiverType() {
            if (!receiverTypeComputed) {
                assert receiverType == null;
                Element element = getElement();
                if (ElementUtils.hasReceiver(element)) {
                    // Initial value of `encl`; might be updated.
                    TypeElement encl = ElementUtils.enclosingTypeElement(element);
                    if (element.getKind() == ElementKind.CONSTRUCTOR) {
                        // Can only reach this branch if we're the constructor of a nested class
                        encl = ElementUtils.enclosingTypeElement(encl.getEnclosingElement());
                    }
                    TypeMirror enclType = encl.asType();
                    if (enclType.getKind() == TypeKind.ERROR) {
                        // Maybe the input is uncompilable, or maybe the type is not completed yet
                        // (see Issue #244).
                        throw new ErrorTypeKindException(
                                "Problem with receiver type of %s.%s: %s [%s %s]",
                                element,
                                element.getEnclosingElement(),
                                enclType,
                                enclType.getKind(),
                                enclType.getClass());
                    }
                    AnnotatedTypeMirror type = createType(enclType, atypeFactory, false);
                    assert type instanceof AnnotatedDeclaredType;
                    receiverType = (AnnotatedDeclaredType) type;
                }
                receiverTypeComputed = true;
                freezeLazyComponent(receiverType);
            }
            return receiverType;
        }

        /**
         * Sets the thrown types of this executable type.
         *
         * @param thrownTypes an unmodifiable list of thrown types to be captured by this method
         */
        /*package-private*/ void setThrownTypes(List<AnnotatedTypeMirror> thrownTypes) {
            this.thrownTypes = thrownTypes;
            thrownTypesComputed = true;
        }

        /**
         * Returns the thrown types of this executable type.
         *
         * @return the thrown types of this executable type
         */
        public List<AnnotatedTypeMirror> getThrownTypes() {
            if (!thrownTypesComputed) {
                assert thrownTypes == null;
                List<? extends TypeMirror> underlyingThrownTypes =
                        ((ExecutableType) underlyingType).getThrownTypes();
                if (underlyingThrownTypes.isEmpty()) {
                    setThrownTypes(Collections.emptyList());
                } else {
                    List<AnnotatedTypeMirror> newThrownTypes =
                            new ArrayList<>(underlyingThrownTypes.size());
                    for (TypeMirror t : underlyingThrownTypes) {
                        if (t.getKind() == TypeKind.ERROR) {
                            // Maybe the input is uncompilable, or maybe the type is not completed
                            // yet (see Issue #244).
                            throw new ErrorTypeKindException(
                                    "Problem with thrown type of %s.%s: %s [%s %s]",
                                    element,
                                    element.getEnclosingElement(),
                                    t,
                                    t.getKind(),
                                    t.getClass());
                        }
                        newThrownTypes.add(createType(t, atypeFactory, false));
                    }
                    setThrownTypes(Collections.unmodifiableList(newThrownTypes));
                }
                freezeLazyComponents(thrownTypes);
            }
            // No need to copy or wrap; it is an unmodifiable list.
            return thrownTypes;
        }

        /**
         * Sets the type variables associated with this executable type.
         *
         * @param types an unmodifiable list of type variables of this executable type to be
         *     captured by this method
         */
        /*package-private*/ void setTypeVariables(List<AnnotatedTypeVariable> types) {
            typeVarTypes = types;
            typeVarTypesComputed = true;
        }

        /**
         * Returns the type variables of this executable type, if any.
         *
         * @return the type variables of this executable type, if any
         */
        public List<AnnotatedTypeVariable> getTypeVariables() {
            if (!typeVarTypesComputed) {
                assert typeVarTypes == null;
                List<? extends TypeVariable> underlyingTypeVariables =
                        ((ExecutableType) underlyingType).getTypeVariables();
                if (underlyingTypeVariables.isEmpty()) {
                    setTypeVariables(Collections.emptyList());
                } else {
                    List<AnnotatedTypeVariable> newTypeVarTypes =
                            new ArrayList<>(underlyingTypeVariables.size());
                    for (TypeMirror t : underlyingTypeVariables) {
                        if (t.getKind() == TypeKind.ERROR) {
                            // Maybe the input is uncompilable, or maybe the type is not completed
                            // yet (see Issue #244).
                            throw new ErrorTypeKindException(
                                    "Problem with type variables of %s.%s: %s [%s %s]",
                                    element,
                                    element.getEnclosingElement(),
                                    t,
                                    t.getKind(),
                                    t.getClass());
                        }
                        newTypeVarTypes.add(
                                (AnnotatedTypeVariable) createType(t, atypeFactory, true));
                    }
                    setTypeVariables(Collections.unmodifiableList(newTypeVarTypes));
                }
                freezeLazyComponents(typeVarTypes);
            }
            // No need to copy or wrap; it is an unmodifiable list.
            return typeVarTypes;
        }

        @Override
        void freezeComponents() {
            // Freeze only already-computed components; do not force lazy initialization.
            if (paramTypesComputed) {
                freezeLazyComponents(paramTypes);
            }
            if (varargType != null) {
                varargType.freeze();
            }
            if (receiverTypeComputed && receiverType != null) {
                receiverType.freeze();
            }
            if (returnTypeComputed && returnType != null) {
                returnType.freeze();
            }
            if (thrownTypesComputed) {
                freezeLazyComponents(thrownTypes);
            }
            if (typeVarTypesComputed) {
                freezeLazyComponents(typeVarTypes);
            }
        }

        @Override
        public AnnotatedExecutableType deepCopy(boolean copyAnnotations) {
            return (AnnotatedExecutableType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedExecutableType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedExecutableType shallowCopy(boolean copyAnnotations) {
            AnnotatedExecutableType type =
                    new AnnotatedExecutableType(getUnderlyingType(), atypeFactory);

            type.setElement(getElement());
            type.setParameterTypes(getParameterTypes());
            if (getVarargType() != null) {
                type.setVarargType(getVarargType());
            } else {
                type.computeVarargType();
            }
            type.setReceiverType(getReceiverType());
            type.setReturnType(getReturnType());
            type.setThrownTypes(getThrownTypes());
            type.setTypeVariables(getTypeVariables());

            return type;
        }

        @Override
        public AnnotatedExecutableType shallowCopy() {
            return shallowCopy(true);
        }

        /**
         * Returns the element of this AnnotatedExecutableType.
         *
         * @return the element of this AnnotatedExecutableType
         */
        public ExecutableElement getElement() {
            return element;
        }

        /**
         * Sets the element of this AnnotatedExecutableType.
         *
         * @param elem the new element for this AnnotatedExecutableType
         */
        public void setElement(ExecutableElement elem) {
            this.element = elem;
        }

        @Override
        public AnnotatedExecutableType getErased() {
            AnnotatedExecutableType type =
                    new AnnotatedExecutableType(
                            (ExecutableType) atypeFactory.types.erasure(getUnderlyingType()),
                            atypeFactory);
            type.setElement(getElement());
            type.setParameterTypes(erasureList(getParameterTypes()));
            if (getVarargType() != null) {
                type.setVarargType(getVarargType().getErased());
            } else {
                type.computeVarargType();
            }
            if (getReceiverType() != null) {
                type.setReceiverType(getReceiverType().getErased());
            } else {
                type.setReceiverType(null);
            }
            type.setReturnType(getReturnType().getErased());
            type.setThrownTypes(erasureList(getThrownTypes()));

            return type;
        }

        /**
         * Returns the erased types corresponding to the given types.
         *
         * @param lst annotated type mirrors
         * @return erased annotated type mirrors in an unmodifiable list
         */
        private List<AnnotatedTypeMirror> erasureList(List<? extends AnnotatedTypeMirror> lst) {
            if (lst.isEmpty()) {
                return Collections.emptyList();
            } else {
                return Collections.unmodifiableList(
                        CollectionsPlume.mapList(AnnotatedTypeMirror::getErased, lst));
            }
        }
    }

    /**
     * Represents Array types in java. A multidimensional array type is represented as an array type
     * whose component type is also an array type.
     */
    public static class AnnotatedArrayType extends AnnotatedTypeMirror {

        private AnnotatedArrayType(ArrayType type, AnnotatedTypeFactory factory) {
            super(type, factory);
        }

        @Override
        public TypeKind getKind() {
            return TypeKind.ARRAY;
        }

        /** The component type of this array type. */
        /*package-private*/ @MonotonicNonNull AnnotatedTypeMirror componentType;

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitArray(this, p);
        }

        @Override
        public ArrayType getUnderlyingType() {
            return (ArrayType) this.underlyingType;
        }

        /**
         * Sets the component type of this array.
         *
         * @param type the component type
         */
        public void setComponentType(AnnotatedTypeMirror type) {
            this.componentType = type;
        }

        /**
         * Returns the component type of this array.
         *
         * @return the component type of this array
         */
        public AnnotatedTypeMirror getComponentType() {
            if (componentType == null) { // lazy init
                setComponentType(
                        createType(
                                ((ArrayType) underlyingType).getComponentType(),
                                atypeFactory,
                                false));
                freezeLazyComponent(componentType);
            }
            return componentType;
        }

        @Override
        void freezeComponents() {
            if (componentType != null) {
                componentType.freeze();
            }
        }

        @Override
        public AnnotatedArrayType deepCopy(boolean copyAnnotations) {
            return (AnnotatedArrayType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedArrayType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedArrayType shallowCopy(boolean copyAnnotations) {
            AnnotatedArrayType type =
                    new AnnotatedArrayType((ArrayType) underlyingType, atypeFactory);
            if (copyAnnotations) {
                type.addAnnotations(this.getAnnotationsField());
            }
            type.setComponentType(getComponentType());
            return type;
        }

        @Override
        public AnnotatedArrayType shallowCopy() {
            return shallowCopy(true);
        }

        /**
         * {@inheritDoc}
         *
         * <p>The erasure of an array type {@code T[]} is {@code |T|[]}. The underlying type is
         * erased along with the component type, so that the two agree: the erasure of {@code
         * List<String>[]} has the underlying type {@code List[]}.
         *
         * @return the erasure of this array type
         */
        @Override
        public AnnotatedArrayType getErased() {
            AnnotatedArrayType at =
                    new AnnotatedArrayType(
                            (ArrayType) atypeFactory.types.erasure(underlyingType), atypeFactory);
            at.addAnnotations(this.getAnnotationsField());
            at.setComponentType(getComponentType().getErased());
            return at;
        }
    }

    /**
     * Throw an exception if the boundType is null or a declaration.
     *
     * @param boundDescription the variety of bound: "Lower", "Super", or "Extends"
     * @param boundType the type being tested
     * @param thisType the object for which boundType is a bound
     */
    private static void checkBound(
            String boundDescription, AnnotatedTypeMirror boundType, AnnotatedTypeMirror thisType) {
        if (boundType == null || boundType.isDeclaration()) {
            throw new BugInCF(
                    "%s bounds should never be null or a declaration.%n  new bound = %s%n  type ="
                            + " %s",
                    boundDescription, boundType, thisType);
        }
    }

    /**
     * Represents a type variable. A type variable may be explicitly declared by a type parameter of
     * a type, method, or constructor. A type variable may also be declared implicitly, as by the
     * capture conversion of a wildcard type argument (see chapter 5 of The Java Language
     * Specification, Third Edition).
     */
    public static class AnnotatedTypeVariable extends AnnotatedTypeMirror {

        private AnnotatedTypeVariable(
                TypeVariable type, AnnotatedTypeFactory atypeFactory, boolean declaration) {
            super(type, atypeFactory);
            this.declaration = declaration;
        }

        @Override
        public TypeKind getKind() {
            return TypeKind.TYPEVAR;
        }

        /** The lower bound of the type variable. */
        private AnnotatedTypeMirror lowerBound;

        /** The upper bound of the type variable. */
        private AnnotatedTypeMirror upperBound;

        private boolean declaration;

        @Override
        public boolean isDeclaration() {
            return declaration;
        }

        @Override
        public void addAnnotation(AnnotationMirror annotation) {
            super.addAnnotation(annotation);
            fixupBoundAnnotations();
        }

        @Override
        public boolean removeAnnotation(AnnotationMirror a) {
            boolean ret = super.removeAnnotation(a);
            if (lowerBound != null) {
                ret |= lowerBound.removeAnnotation(a);
            }
            if (upperBound != null) {
                ret |= upperBound.removeAnnotation(a);
            }
            return ret;
        }

        /**
         * {@inheritDoc}
         *
         * <p>Also clears both bounds' annotations, for the same reason {@link
         * #removeAnnotation(AnnotationMirror)} does: leaving a bound's annotations in place while
         * clearing only this type variable's own primary annotation would let a bound keep a stale
         * qualifier that a caller clearing this type is trying to discard, with no local signal
         * that the two had gone out of sync.
         */
        @Override
        public void clearAnnotations() {
            super.clearAnnotations();
            if (lowerBound != null) {
                lowerBound.clearAnnotations();
            }
            if (upperBound != null) {
                upperBound.clearAnnotations();
            }
        }

        /**
         * Change whether this {@code AnnotatedTypeVariable} is considered a use or a declaration
         * (use this method with caution).
         *
         * @param declaration true if this type variable should be considered a declaration
         */
        public void setDeclaration(boolean declaration) {
            this.declaration = declaration;
        }

        @Override
        public AnnotatedTypeVariable asUse() {
            if (!this.isDeclaration()) {
                return this;
            }

            AnnotatedTypeVariable result = this.shallowCopy();
            result.declaration = false;
            Map<TypeVariable, AnnotatedTypeMirror> mapping = new HashMap<>(4);
            mapping.put(getUnderlyingType(), result);
            atypeFactory
                    .getTypeVarSubstitutor()
                    .substituteInBoundsWithoutCopyingTypeArguments(
                            mapping, Collections.singletonList(result));

            return result;
        }

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitTypeVariable(this, p);
        }

        @Override
        public TypeVariable getUnderlyingType() {
            return (TypeVariable) this.underlyingType;
        }

        /**
         * Set the lower bound of this variable type.
         *
         * <p>Returns the lower bound of this type variable. While a type parameter cannot include
         * an explicit lower bound declaration, capture conversion can produce a type variable with
         * a non-trivial lower bound. Type variables otherwise have a lower bound of NullType.
         *
         * <p>This method is for framework usage only.
         *
         * @param type the lower bound type
         */
        public void setLowerBound(AnnotatedTypeMirror type) {
            checkBound("Lower", type, this);
            this.lowerBound = type;
            fixupBoundAnnotations();
        }

        /**
         * Returns the lower bound field directly, bypassing any lazy initialization. This method is
         * necessary to prevent infinite recursions in initialization. In general, prefer
         * getLowerBound.
         *
         * @return the lower bound field
         */
        public AnnotatedTypeMirror getLowerBoundField() {
            return lowerBound;
        }

        /**
         * Returns the lower bound type of this type variable.
         *
         * @return the lower bound type of this type variable
         */
        public AnnotatedTypeMirror getLowerBound() {
            if (lowerBound == null) { // lazy init
                initializeBounds();
            }
            return lowerBound;
        }

        /**
         * Initializes both bounds from the underlying type. A use also gets the annotations written
         * on the bounds of its declaration, in the declaration's element or in an annotation file,
         * as a use created from a tree or for an element has them (see {@code
         * TypeFromTypeTreeVisitor#getTypeVariableFromDeclaration} and {@code TypeVarUseApplier}).
         * Otherwise the bounds of a use created from a {@link TypeMirror}, such as in a supertype
         * taken from a class's element, would only be defaulted. A use that {@link
         * BoundsInitializer} creates inside a bound, such as {@code S} in {@code T extends
         * Comparable<S>}, is not annotated: its bounds are set eagerly, and annotating them could
         * create such a use again, without end for an F-bound.
         */
        private void initializeBounds() {
            BoundsInitializer.initializeBounds(this);
            if (annotatesBoundsFromDeclaration()) {
                ElementAnnotationApplier.annotateTypeVariableUse(this, atypeFactory);
            }
            fixupBoundAnnotations();
            freezeLazyComponent(lowerBound);
            freezeLazyComponent(upperBound);
        }

        /**
         * Returns true if lazily initializing the bounds of this type variable annotates them from
         * its declaration (see {@link #initializeBounds}): it is a use, not a declaration or a
         * captured type variable, and no annotation file is being parsed (the parser annotates the
         * types it creates).
         *
         * @return true if lazily initializing the bounds of this type variable annotates them from
         *     its declaration
         */
        /*package-private*/ boolean annotatesBoundsFromDeclaration() {
            return !declaration
                    && !TypesUtils.isCapturedTypeVariable(getUnderlyingType())
                    && !atypeFactory.isParsingAnnotationFile();
        }

        // If the lower bound was not present in underlyingType, then its annotation was defaulted
        // from the AnnotatedTypeFactory.  If the lower bound annotation is a supertype of the upper
        // bound annotation, then the type is ill-formed.  In that case, change the defaulted lower
        // bound to be consistent with the explicitly-written upper bound.
        //
        // As a concrete example, if the default annotation is @Nullable, then the type "X extends
        // @NonNull Y" should not be converted into "X extends @NonNull Y super @Nullable
        // bottomtype" but be converted into "X extends @NonNull Y super @NonNull bottomtype".
        //
        // In addition, ensure consistency of annotations on type variables
        // and the upper bound. Assume class C<X extends @Nullable Object>.
        // The type of "@Nullable X" has to be "@Nullable X extends @Nullable Object",
        // because otherwise the annotations are inconsistent.
        private void fixupBoundAnnotations() {
            if (!this.getAnnotationsField().isEmpty()) {
                AnnotationMirrorSet newAnnos = this.getAnnotationsField();
                if (upperBound != null) {
                    upperBound.replaceAnnotations(newAnnos);
                }

                // Note:
                // if the lower bound is a type variable then when we place annotations on the
                // primary annotation this will actually cause the type variable to be exact and
                // propagate the primary annotation to the type variable because primary annotations
                // overwrite the upper and lower bounds of type variables when
                // getUpperBound/getLowerBound is called.
                if (lowerBound != null) {
                    lowerBound.replaceAnnotations(newAnnos);
                }
            }
        }

        /**
         * Set the upper bound of this variable type.
         *
         * <p>This method is for framework usage only.
         *
         * @param type the upper bound type
         */
        public void setUpperBound(AnnotatedTypeMirror type) {
            checkBound("Upper", type, this);
            this.upperBound = type;
            fixupBoundAnnotations();
        }

        /**
         * Returns the upper bound field directly, bypassing any lazy initialization. This method is
         * necessary to prevent infinite recursions in initialization. In general, prefer
         * getUpperBound.
         *
         * @return the upper bound field
         */
        public AnnotatedTypeMirror getUpperBoundField() {
            return upperBound;
        }

        /**
         * Returns the upper bound of the type variable, possibly lazily initializing it. Attention:
         * If the upper bound is lazily initialized, it contains only the annotations written on the
         * declaration's bound, not the defaults! Callers of the method have to make sure that an
         * AnnotatedTypeFactory first processed the bound.
         *
         * @return the upper bound type of this type variable
         */
        public AnnotatedTypeMirror getUpperBound() {
            if (upperBound == null) { // lazy init
                initializeBounds();
            }
            return upperBound;
        }

        @Override
        void freezeComponents() {
            if (upperBound != null) {
                upperBound.freeze();
            }
            if (lowerBound != null) {
                lowerBound.freeze();
            }
        }

        /**
         * Returns the upper and lower bounds of this type variable, forcing their lazy
         * initialization if necessary.
         *
         * @return the bounds of this type variable
         */
        public AnnotatedTypeParameterBounds getBounds() {
            return new AnnotatedTypeParameterBounds(getUpperBound(), getLowerBound());
        }

        /**
         * Returns the upper and lower bound fields of this type variable directly, without forcing
         * lazy initialization (the fields may be null).
         *
         * @return the bound fields of this type variable
         */
        public AnnotatedTypeParameterBounds getBoundFields() {
            return new AnnotatedTypeParameterBounds(getUpperBoundField(), getLowerBoundField());
        }

        @Override
        public AnnotatedTypeVariable deepCopy(boolean copyAnnotations) {
            return (AnnotatedTypeVariable) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedTypeVariable deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedTypeVariable shallowCopy(boolean copyAnnotations) {
            // Because type variables can refer to themselves, they can't be shallow copied, so
            // return a deep copy instead.
            AnnotatedTypeVariable type = deepCopy(true);
            if (!copyAnnotations) {
                type.getAnnotationsField().clear();
            }
            return type;
        }

        @Override
        public AnnotatedTypeVariable shallowCopy() {
            return shallowCopy(true);
        }

        /**
         * This method will traverse the upper bound of this type variable calling getErased until
         * it finds the concrete upper bound. e.g.
         *
         * <pre>{@code  <E extends T>, T extends S, S extends List<String>>}</pre>
         *
         * A call to getErased will return the type List
         *
         * @return the erasure of the upper bound of this type
         *     <p>IMPORTANT NOTE: getErased should always return a FRESH object. This will occur for
         *     type variables if all other getErased methods are implemented appropriately.
         *     Therefore, to avoid extra copy calls, this method will not call deepCopy on
         *     getUpperBound
         */
        @Override
        public AnnotatedTypeMirror getErased() {
            // |T extends A&B| = |A|
            return this.getUpperBound().getErased();
        }
    }

    /**
     * A pseudo-type used where no actual type is appropriate. The kinds of NoType are:
     *
     * <ul>
     *   <li>VOID -- corresponds to the keyword void.
     *   <li>PACKAGE -- the pseudo-type of a package element.
     *   <li>NONE -- used in other cases where no actual type is appropriate; for example, the
     *       superclass of java.lang.Object.
     * </ul>
     */
    public static class AnnotatedNoType extends AnnotatedTypeMirror {

        private AnnotatedNoType(NoType type, AnnotatedTypeFactory factory) {
            super(type, factory);
        }

        // No need for methods
        // Might like to override annotate(), include(), execlude()
        // AS NoType does not accept any annotations

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitNoType(this, p);
        }

        @Override
        public NoType getUnderlyingType() {
            return (NoType) this.underlyingType;
        }

        @Override
        public AnnotatedNoType deepCopy(boolean copyAnnotations) {
            return (AnnotatedNoType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedNoType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedNoType shallowCopy(boolean copyAnnotations) {
            AnnotatedNoType type = new AnnotatedNoType((NoType) underlyingType, atypeFactory);
            if (copyAnnotations) {
                type.addAnnotations(this.getAnnotationsField());
            }
            return type;
        }

        @Override
        public AnnotatedNoType shallowCopy() {
            return shallowCopy(true);
        }
    }

    /** Represents the null type. This is the type of the expression {@code null}. */
    public static class AnnotatedNullType extends AnnotatedTypeMirror {

        private AnnotatedNullType(NullType type, AnnotatedTypeFactory factory) {
            super(type, factory);
        }

        @Override
        public TypeKind getKind() {
            return TypeKind.NULL;
        }

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitNull(this, p);
        }

        @Override
        public NullType getUnderlyingType() {
            return (NullType) this.underlyingType;
        }

        @Override
        public AnnotatedNullType deepCopy(boolean copyAnnotations) {
            return (AnnotatedNullType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedNullType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedNullType shallowCopy(boolean copyAnnotations) {
            AnnotatedNullType type = new AnnotatedNullType((NullType) underlyingType, atypeFactory);
            if (copyAnnotations) {
                type.addAnnotations(this.getAnnotationsField());
            }
            return type;
        }

        @Override
        public AnnotatedNullType shallowCopy() {
            return shallowCopy(true);
        }
    }

    /**
     * Represents a primitive type. These include {@code boolean}, {@code byte}, {@code short},
     * {@code int}, {@code long}, {@code char}, {@code float}, and {@code double}.
     */
    public static class AnnotatedPrimitiveType extends AnnotatedTypeMirror {

        private AnnotatedPrimitiveType(PrimitiveType type, AnnotatedTypeFactory factory) {
            super(type, factory);
        }

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitPrimitive(this, p);
        }

        @Override
        public PrimitiveType getUnderlyingType() {
            return (PrimitiveType) this.underlyingType;
        }

        @Override
        public AnnotatedPrimitiveType deepCopy(boolean copyAnnotations) {
            return (AnnotatedPrimitiveType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedPrimitiveType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedPrimitiveType shallowCopy(boolean copyAnnotations) {
            AnnotatedPrimitiveType type =
                    new AnnotatedPrimitiveType((PrimitiveType) underlyingType, atypeFactory);
            if (copyAnnotations) {
                type.addAnnotations(this.getAnnotationsField());
            }
            return type;
        }

        @Override
        public AnnotatedPrimitiveType shallowCopy() {
            return shallowCopy(true);
        }
    }

    /**
     * Represents a wildcard type argument. Examples include:
     *
     * <p>? ? extends Number ? super T
     *
     * <p>A wildcard may have its upper bound explicitly set by an extends clause, its lower bound
     * explicitly set by a super clause, or neither (but not both).
     */
    public static class AnnotatedWildcardType extends AnnotatedTypeMirror {
        /** Lower ({@code super}) bound. */
        private AnnotatedTypeMirror superBound;

        /** Upper ({@code extends} bound. */
        private AnnotatedTypeMirror extendsBound;

        /**
         * True if this is a type argument for a type whose {@code #underlyingType} is raw. The
         * Checker Framework gives raw types wildcard type arguments so that the annotated type can
         * be used as if the annotated type was not raw.
         */
        private boolean typeArgOfRawType = false;

        /**
         * The type variable to which this wildcard is an argument. Used to initialize the upper
         * bound of unbounded wildcards and wildcards in raw types.
         */
        @SuppressWarnings("nullness") // is reset during initialization
        private @NonNull TypeVariable typeVariable = null;

        private AnnotatedWildcardType(WildcardType type, AnnotatedTypeFactory factory) {
            super(type, factory);
        }

        @Override
        public TypeKind getKind() {
            return TypeKind.WILDCARD;
        }

        @Override
        public void addAnnotation(AnnotationMirror annotation) {
            super.addAnnotation(annotation);
            fixupBoundAnnotations();
        }

        @Override
        public boolean removeAnnotation(AnnotationMirror a) {
            boolean ret = super.removeAnnotation(a);
            if (superBound != null) {
                ret |= superBound.removeAnnotation(a);
            }
            if (extendsBound != null) {
                ret |= extendsBound.removeAnnotation(a);
            }
            return ret;
        }

        /**
         * {@inheritDoc}
         *
         * <p>Also clears both bounds' annotations, for the same reason {@link
         * #removeAnnotation(AnnotationMirror)} does: leaving a bound's annotations in place while
         * clearing only this wildcard's own primary annotation would let a bound keep a stale
         * qualifier that a caller clearing this type is trying to discard, with no local signal
         * that the two had gone out of sync.
         */
        @Override
        public void clearAnnotations() {
            super.clearAnnotations();
            if (superBound != null) {
                superBound.clearAnnotations();
            }
            if (extendsBound != null) {
                extendsBound.clearAnnotations();
            }
        }

        /**
         * Sets the super bound of this wildcard.
         *
         * <p>This method is for framework usage only.
         *
         * @param type the type of the lower bound
         */
        public void setSuperBound(AnnotatedTypeMirror type) {
            checkBound("Super", type, this);
            this.superBound = type;
            fixupBoundAnnotations();
        }

        public AnnotatedTypeMirror getSuperBoundField() {
            return superBound;
        }

        /**
         * Returns the lower bound of this wildcard. If no lower bound is explicitly declared,
         * returns an {@link AnnotatedNullType}.
         *
         * @return the lower bound of this wildcard, or an {@link AnnotatedNullType} if none is
         *     explicitly declared
         */
        public AnnotatedTypeMirror getSuperBound() {
            if (superBound == null) {
                BoundsInitializer.initializeBounds(this);
                fixupBoundAnnotations();
                freezeLazyComponent(superBound);
                freezeLazyComponent(extendsBound);
            }
            return this.superBound;
        }

        /**
         * Sets the upper bound of this wildcard.
         *
         * <p>This method is for framework usage only.
         *
         * @param type the type of the upper bound
         */
        public void setExtendsBound(AnnotatedTypeMirror type) {
            checkBound("Extends", type, this);
            this.extendsBound = type;
            fixupBoundAnnotations();
        }

        public AnnotatedTypeMirror getExtendsBoundField() {
            return extendsBound;
        }

        /**
         * Returns the upper bound of this wildcard. If no upper bound is explicitly declared,
         * returns the upper bound of the type variable to which the wildcard is bound.
         *
         * @return the upper bound of this wildcard. If no upper bound is explicitly declared,
         *     returns the upper bound of the type variable to which the wildcard is bound.
         */
        public AnnotatedTypeMirror getExtendsBound() {
            if (extendsBound == null) {
                BoundsInitializer.initializeBounds(this);
                fixupBoundAnnotations();
                freezeLazyComponent(extendsBound);
                freezeLazyComponent(superBound);
            }
            return this.extendsBound;
        }

        @Override
        void freezeComponents() {
            if (extendsBound != null) {
                extendsBound.freeze();
            }
            if (superBound != null) {
                superBound.freeze();
            }
        }

        /**
         * Copies this wildcard's primary annotations onto its extends and super bounds, replacing
         * any existing annotations in the same hierarchy. Has no effect if this wildcard has no
         * primary annotations or the bounds are not yet initialized.
         */
        private void fixupBoundAnnotations() {
            if (!this.getAnnotationsField().isEmpty()) {
                if (superBound != null) {
                    superBound.replaceAnnotations(this.getAnnotationsField());
                }
                if (extendsBound != null) {
                    extendsBound.replaceAnnotations(this.getAnnotationsField());
                }
            }
        }

        /**
         * Sets type variable to which this wildcard is an argument. This method should only be
         * called during initialization of the type.
         *
         * @param typeParameterElement the type variable to which this wildcard is an argument
         */
        /*package-private*/ void setTypeVariable(TypeParameterElement typeParameterElement) {
            this.typeVariable = (TypeVariable) typeParameterElement.asType();
        }

        /**
         * Sets type variable to which this wildcard is an argument. This method should only be
         * called during initialization of the type.
         *
         * @param typeVariable the type variable to which this wildcard is an argument
         */
        /*package-private*/ void setTypeVariable(TypeVariable typeVariable) {
            this.typeVariable = typeVariable;
        }

        /**
         * Returns the type variable to which this wildcard is an argument. Used to initialize the
         * upper bound of wildcards in raw types.
         *
         * @return the type variable to which this wildcard is an argument
         */
        public TypeVariable getTypeVariable() {
            return typeVariable;
        }

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitWildcard(this, p);
        }

        @Override
        public WildcardType getUnderlyingType() {
            return (WildcardType) this.underlyingType;
        }

        @Override
        public AnnotatedWildcardType deepCopy(boolean copyAnnotations) {
            return (AnnotatedWildcardType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedWildcardType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedWildcardType shallowCopy(boolean copyAnnotations) {
            // Because wildcards can refer to themselves, they can't be shallow copied, so return a
            // deep copy instead.
            AnnotatedWildcardType type = deepCopy(true);
            if (!copyAnnotations) {
                type.getAnnotationsField().clear();
            }
            return type;
        }

        @Override
        public AnnotatedWildcardType shallowCopy() {
            return shallowCopy(true);
        }

        /**
         * @see
         *     org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable#getErased()
         */
        @Override
        public AnnotatedTypeMirror getErased() {
            // |? extends A&B| = |A|
            return getExtendsBound().getErased();
        }

        /** Set that this wildcard is a type argument of a raw type. */
        public void setTypeArgOfRawType() {
            typeArgOfRawType = true;
        }

        /**
         * Returns true if this is a type argument to a type whose {@code #underlyingType} is raw.
         * The Checker Framework gives raw types wildcard type arguments so that the annotated type
         * can be used as if the annotated type was not raw.
         *
         * @return true if this is a type argument to a type whose {@code #underlyingType} is raw
         */
        public boolean isTypeArgOfRawType() {
            return typeArgOfRawType;
        }
    }

    /**
     * Represents an intersection type.
     *
     * <p>For example: {@code MyObject & Serializable & Comparable<MyObject>}
     */
    public static class AnnotatedIntersectionType extends AnnotatedTypeMirror {

        /**
         * A list of the bounds of this which are also its direct super types.
         *
         * <p>Is set by {@link #shallowCopy}.
         */
        protected List<AnnotatedTypeMirror> bounds;

        /**
         * Creates an {@code AnnotatedIntersectionType} with the underlying type {@code type}. The
         * result contains no annotations.
         *
         * @param type underlying kind of this type
         * @param atypeFactory the factory used to construct this intersection type
         */
        private AnnotatedIntersectionType(
                IntersectionType type, AnnotatedTypeFactory atypeFactory) {
            super(type, atypeFactory);
        }

        @Override
        public TypeKind getKind() {
            return TypeKind.INTERSECTION;
        }

        /**
         * {@inheritDoc}
         *
         * <p>Also, copies {@code a} to all the bounds.
         *
         * @param annotation the annotation to add
         */
        @Override
        public void addAnnotation(AnnotationMirror annotation) {
            super.addAnnotation(annotation);
            if (bounds != null) {
                for (AnnotatedTypeMirror bound : bounds) {
                    bound.replaceAnnotation(annotation);
                }
            }
        }

        @Override
        public boolean removeAnnotation(AnnotationMirror a) {
            boolean ret = super.removeAnnotation(a);
            if (bounds != null) {
                for (AnnotatedTypeMirror bound : bounds) {
                    ret |= bound.removeAnnotation(a);
                }
            }
            return ret;
        }

        /**
         * {@inheritDoc}
         *
         * <p>Also clears every bound's annotations, for the same reason {@link
         * #removeAnnotation(AnnotationMirror)} does: leaving a bound's annotations in place while
         * clearing only the intersection's own primary annotation would let a bound keep a stale
         * qualifier that a caller clearing this type is trying to discard, with no local signal
         * that the two had gone out of sync.
         */
        @Override
        public void clearAnnotations() {
            super.clearAnnotations();
            if (bounds != null) {
                for (AnnotatedTypeMirror bound : bounds) {
                    bound.clearAnnotations();
                }
            }
        }

        /**
         * Copies {@link #primaryAnnotations} to all the bounds, replacing any existing annotations
         * in the same hierarchy. Is called only when the bounds were just created. The primary
         * annotations of this type were then added by {@link #addAnnotation}, so the result is the
         * same as if the bounds had been created before that.
         */
        private void fixupBoundAnnotations() {
            if (!this.getAnnotationsField().isEmpty()) {
                AnnotationMirrorSet newAnnos = this.getAnnotationsField();
                if (bounds != null) {
                    for (AnnotatedTypeMirror bound : bounds) {
                        bound.replaceAnnotations(newAnnos);
                    }
                }
            }
        }

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitIntersection(this, p);
        }

        @Override
        public IntersectionType getUnderlyingType() {
            return (IntersectionType) super.getUnderlyingType();
        }

        @Override
        public AnnotatedIntersectionType deepCopy(boolean copyAnnotations) {
            return (AnnotatedIntersectionType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedIntersectionType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedIntersectionType shallowCopy(boolean copyAnnotations) {
            AnnotatedIntersectionType type =
                    new AnnotatedIntersectionType((IntersectionType) underlyingType, atypeFactory);
            if (copyAnnotations) {
                type.addAnnotations(this.getAnnotationsField());
            }
            type.bounds = this.bounds;
            return type;
        }

        @Override
        public AnnotatedIntersectionType shallowCopy() {
            return shallowCopy(true);
        }

        /**
         * {@inheritDoc}
         *
         * <p>The erasure of an intersection type {@code A & B} is {@code |A|}, the erasure of its
         * first bound.
         *
         * @return the erasure of the first bound of this intersection type
         */
        @Override
        public AnnotatedTypeMirror getErased() {
            return getBounds().get(0).getErased();
        }

        /**
         * {@inheritDoc}
         *
         * <p>This returns the same types as {@link #getBounds()}.
         *
         * @return the direct super types of this
         */
        @Override
        public List<? extends AnnotatedTypeMirror> directSupertypes() {
            return getBounds();
        }

        /**
         * This returns the bounds of the intersection type. Although only declared types can appear
         * in an explicitly written intersections, during capture conversion, intersections with
         * other kinds of types are created.
         *
         * <p>This returns the same types as {@link #directSupertypes()}.
         *
         * <p>The returned bounds are homogenized, except for a type variable without a primary
         * annotation, see {@link #restrictBounds}: {@link #summarizeBounds()} summarized the
         * bounds' qualifiers into one qualifier per hierarchy and wrote that summary onto the
         * bounds, so a bound's own qualifier is not recoverable from this method, only from the
         * summary. This is not just a precision optimization: {@link DefaultTypeHierarchy}'s
         * intersection subtyping methods (for example {@code visitIntersection_Type}) read only
         * this method, never this intersection's own primary annotation directly, so a hierarchy
         * left un-homogenized on a bound would not be seen by ordinary subtype checks at all.
         * Homogenizing can also be strictly more precise than keeping each bound's own qualifier: a
         * hierarchy that only one bound constrains is propagated to the others rather than
         * defaulted away. For example, in {@code @Odd Number & Cloneable} the {@code @Odd} summary
         * is written onto the {@code Cloneable} bound, so a value of the intersection is
         * {@code @Odd} when viewed as {@code Cloneable}; per-bound qualifiers would instead default
         * that view to top.
         *
         * @return the bounds of this, which are also the direct super types of this
         */
        public List<AnnotatedTypeMirror> getBounds() {
            if (bounds == null) {
                List<? extends TypeMirror> ubounds =
                        ((IntersectionType) underlyingType).getBounds();
                List<AnnotatedTypeMirror> res =
                        CollectionsPlume.mapList(
                                (TypeMirror bnd) -> createType(bnd, atypeFactory, false), ubounds);
                bounds = Collections.unmodifiableList(res);
                fixupBoundAnnotations();
                freezeLazyComponents(bounds);
            }
            return bounds;
        }

        /**
         * Summarizes this intersection's bounds into its own primary annotation, one hierarchy at a
         * time: the first bound's qualifier there, or, if a later bound's qualifier conflicts,
         * whatever {@link
         * AnnotatedTypeFactory#combineIntersectionBoundAnnotationsInHierarchy(AnnotationMirror,
         * AnnotationMirror, QualifierHierarchy)} returns. Adding the result as this intersection's
         * own primary annotation homogenizes it onto the bounds (see {@link #restrictBounds}); a
         * bound whose own annotation differs from the summary does not keep it, so {@code
         * BaseTypeVisitor.checkExplicitAnnotationsOnIntersectionBounds} warns when that annotation
         * was explicit. See {@code framework/tests/lubglb/IntersectionBoundOrderA.java}.
         *
         * <p>This reads each bound's qualifier via {@link #getAnnotationInHierarchy}, so it
         * reflects whatever is on a bound when this method runs, uniformly whether that came from
         * an explicit annotation or from defaulting &mdash; there is no separate explicit-only
         * variant of this method. Which of those two a given caller sees depends only on when in
         * the pipeline it calls this method: {@code QualifierDefaults} calls it, for a type
         * variable's own intersection upper bound, only after each bound has already been
         * independently defaulted, so the combining hook sees every bound's real qualifier; calling
         * it any earlier for that position would see only bounds' explicit annotations, since
         * defaulting has not run yet. A type variable's own intersection upper bound is summarized
         * only when the enclosing {@code AnnotatedTypeFactory} runs {@code QualifierDefaults}; one
         * that does not (there is one in this repository, used only for debugging output) leaves it
         * unsummarized.
         *
         * <p>For an intersection cast target, {@code PropagationTreeAnnotator#visitTypeCast} calls
         * this method, after it gave each bound the cast operand's qualifier in every hierarchy in
         * which that bound has no written qualifier, as for the target of a cast to a
         * non-intersection type. See {@code framework/tests/lubglb/IntersectionCastBounds.java}.
         */
        public void summarizeBounds() {
            QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
            AnnotationMirrorSet annos = new AnnotationMirrorSet();
            List<AnnotatedTypeMirror> theBounds = getBounds();
            for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
                AnnotationMirror summary = null;
                for (AnnotatedTypeMirror bound : theBounds) {
                    AnnotationMirror qual = bound.getAnnotationInHierarchy(top);
                    if (qual == null) {
                        continue;
                    }
                    if (summary == null) {
                        summary = qual;
                    } else if (!AnnotationUtils.areSame(summary, qual)) {
                        AnnotationMirror combined =
                                atypeFactory.combineIntersectionBoundAnnotationsInHierarchy(
                                        summary, qual, qualHierarchy);
                        if (combined != null) {
                            summary = combined;
                        }
                    }
                }
                if (summary == null) {
                    // Every bound is a type variable without a primary annotation.
                    summary = getAnnotationInHierarchy(top);
                }
                if (summary != null) {
                    annos.add(summary);
                }
            }
            // Clear first: summarizeBounds is a full recomputation, so a hierarchy with no
            // contributing bound must be dropped from both the intersection and its bounds, not
            // preserved from an earlier summary. Do not clear a type variable, because that would
            // clear its bounds, too.
            super.clearAnnotations();
            for (AnnotatedTypeMirror bound : theBounds) {
                if (bound.getKind() != TypeKind.TYPEVAR) {
                    bound.clearAnnotations();
                }
            }
            restrictBounds(annos);
        }

        /**
         * Replaces the primary annotations of this intersection in the hierarchies of {@code
         * annos}, and restricts the bounds to them.
         *
         * <p>A bound that is not a type variable gets {@code annos} as its primary annotations. The
         * bounds of a declared intersection are never type variables, but those of the greatest
         * lower bound of two types can be, as in the upper bound {@code B & Named} of the capture
         * of {@code ? extends B} for a type parameter {@code T extends Named}. A type variable
         * without a primary annotation keeps none, because one would also change its lower bound:
         * {@code @Nullable B} is not a subtype of {@code B}. Only the upper bound of the type
         * variable is restricted, if it is not within {@code annos}. The same holds for a type
         * variable that is itself that upper bound, as {@code B} for {@code C extends B}.
         *
         * @param annos the annotations for this type
         */
        public void restrictBounds(Collection<? extends AnnotationMirror> annos) {
            QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
            // Create the bounds before changing the primary annotations, because `getBounds` adds
            // those to every bound that it creates, including the type variables.
            List<AnnotatedTypeMirror> theBounds = getBounds();
            for (AnnotationMirror anno : annos) {
                // Do not call the overriding methods of this class, which change every bound.
                AnnotationMirror old = getAnnotationInHierarchy(anno);
                if (old != null) {
                    super.removeAnnotation(old);
                }
                super.addAnnotation(anno);
            }
            for (AnnotatedTypeMirror bound : theBounds) {
                if (bound.getKind() != TypeKind.TYPEVAR) {
                    bound.replaceAnnotations(annos);
                    continue;
                }
                for (AnnotationMirror anno : annos) {
                    if (bound.hasAnnotationInHierarchy(anno)) {
                        bound.replaceAnnotation(anno);
                        continue;
                    }
                    AnnotationMirror upperAnno = bound.getEffectiveAnnotationInHierarchy(anno);
                    if (upperAnno == null
                            || !qualHierarchy.isSubtypeQualifiersOnly(upperAnno, anno)) {
                        restrictUpperBound((AnnotatedTypeVariable) bound, anno);
                    }
                }
            }
        }

        /**
         * Restricts the upper bound of {@code typeVar} to {@code anno}. If the upper bound is a
         * type variable without a primary annotation in the hierarchy, as for {@code C extends B},
         * then it keeps none and its upper bound is restricted instead.
         *
         * @param typeVar a type variable without a primary annotation in the hierarchy of {@code
         *     anno}; its upper bound is side-effected by this method
         * @param anno the annotation for the upper bound
         */
        private static void restrictUpperBound(
                AnnotatedTypeVariable typeVar, AnnotationMirror anno) {
            AnnotatedTypeMirror upperBound = typeVar.getUpperBound();
            if (upperBound.getKind() == TypeKind.TYPEVAR
                    && !upperBound.hasAnnotationInHierarchy(anno)) {
                restrictUpperBound((AnnotatedTypeVariable) upperBound, anno);
            } else if (upperBound.getKind() == TypeKind.INTERSECTION) {
                ((AnnotatedIntersectionType) upperBound)
                        .restrictBounds(Collections.singletonList(anno));
            } else {
                upperBound.replaceAnnotation(anno);
            }
        }

        @Override
        void freezeComponents() {
            freezeLazyComponents(bounds);
        }

        /**
         * Sets the bounds. Does not change their annotations: a caller that changes the primary
         * annotations of this type does so after this call.
         *
         * @param bounds a list of bounds to be captured by this method
         */
        public void setBounds(List<AnnotatedTypeMirror> bounds) {
            this.bounds = bounds;
        }
    }

    /**
     * Represents a union type, the type of a multi-catch parameter (for example, {@code catch
     * (IOException | SQLException e)}).
     *
     * <p>The primary annotation of this type should be a supertype of the qualifiers of its
     * alternatives ({@link #getAlternatives()}), since every alternative must be assignable to a
     * catch parameter of this union type; this class does not enforce that. The subtype relation
     * compares the alternatives, so they follow a change of the primary annotation: {@link
     * #replaceAnnotation}, {@link #removeAnnotation}, {@link #removeAnnotationInHierarchy}, and
     * {@link #clearAnnotations} also apply to every alternative. Otherwise, for example, the
     * alternatives of the substitute for {@code @Nullable T} would keep the qualifiers of the type
     * argument.
     *
     * <p>Unlike {@link AnnotatedIntersectionType}, {@link AnnotatedTypeVariable}, and {@link
     * AnnotatedWildcardType}, {@link #addAnnotation} does not overwrite the qualifier of a
     * component: it adds the annotation only to an alternative that has no annotation in the same
     * hierarchy, so that a default for the parameter does not overwrite a qualifier that is written
     * on an alternative. {@link
     * org.checkerframework.common.basetype.BaseTypeVisitor#checkExceptionParameter} and {@link
     * org.checkerframework.common.basetype.BaseTypeVisitor#checkThrownExpression} validate this
     * type's own primary annotation and, if that is valid, each alternative.
     */
    // TODO: Ensure union types are handled everywhere.
    // TODO: Should field "annotations" contain anything?
    public static class AnnotatedUnionType extends AnnotatedTypeMirror {

        /**
         * Creates a new AnnotatedUnionType.
         *
         * @param type underlying kind of this type
         * @param atypeFactory type factory
         */
        private AnnotatedUnionType(UnionType type, AnnotatedTypeFactory atypeFactory) {
            super(type, atypeFactory);
        }

        @Override
        public TypeKind getKind() {
            return TypeKind.UNION;
        }

        /**
         * {@inheritDoc}
         *
         * <p>Also adds {@code annotation} to every alternative that has no annotation in the same
         * hierarchy.
         */
        @Override
        public void addAnnotation(AnnotationMirror annotation) {
            super.addAnnotation(annotation);
            if (alternatives != null) {
                for (AnnotatedDeclaredType alternative : alternatives) {
                    alternative.addMissingAnnotation(annotation);
                }
            }
        }

        /**
         * {@inheritDoc}
         *
         * <p>Also removes the annotation in the hierarchy of {@code a} from every alternative, even
         * if it differs from the primary annotation of this type. Therefore, {@link
         * #replaceAnnotation} replaces the annotation of every alternative.
         */
        @Override
        public boolean removeAnnotationInHierarchy(AnnotationMirror a) {
            boolean ret = super.removeAnnotationInHierarchy(a);
            if (alternatives != null) {
                for (AnnotatedDeclaredType alternative : alternatives) {
                    ret |= alternative.removeAnnotationInHierarchy(a);
                }
            }
            return ret;
        }

        /**
         * {@inheritDoc}
         *
         * <p>Also removes {@code a} from every alternative. An alternative with a different
         * annotation in the same hierarchy keeps it; see {@link #removeAnnotationInHierarchy}.
         */
        @Override
        public boolean removeAnnotation(AnnotationMirror a) {
            boolean ret = super.removeAnnotation(a);
            if (alternatives != null) {
                for (AnnotatedDeclaredType alternative : alternatives) {
                    ret |= alternative.removeAnnotation(a);
                }
            }
            return ret;
        }

        /**
         * {@inheritDoc}
         *
         * <p>Also clears the annotations of every alternative.
         */
        @Override
        public void clearAnnotations() {
            super.clearAnnotations();
            if (alternatives != null) {
                for (AnnotatedDeclaredType alternative : alternatives) {
                    alternative.clearAnnotations();
                }
            }
        }

        @Override
        public <R, P> R accept(AnnotatedTypeVisitor<R, P> v, P p) {
            return v.visitUnion(this, p);
        }

        @Override
        public AnnotatedUnionType deepCopy(boolean copyAnnotations) {
            return (AnnotatedUnionType) new AnnotatedTypeCopier(copyAnnotations).visit(this);
        }

        @Override
        public AnnotatedUnionType deepCopy() {
            return deepCopy(true);
        }

        @Override
        public AnnotatedUnionType shallowCopy(boolean copyAnnotations) {
            AnnotatedUnionType type =
                    new AnnotatedUnionType((UnionType) underlyingType, atypeFactory);
            if (copyAnnotations) {
                type.addAnnotations(this.getAnnotationsField());
            }
            if (alternatives != null) {
                // Not shared: changing the annotations of the copy changes its alternatives.
                type.alternatives =
                        Collections.unmodifiableList(
                                CollectionsPlume.mapList(
                                        alternative -> alternative.shallowCopy(copyAnnotations),
                                        alternatives));
            }
            return type;
        }

        @Override
        public AnnotatedUnionType shallowCopy() {
            return shallowCopy(true);
        }

        /**
         * The types that are unioned to form this AnnotatedUnionType.
         *
         * <p>Is set by {@link #getAlternatives} and {@link #shallowCopy}.
         */
        protected @MonotonicNonNull List<AnnotatedDeclaredType> alternatives;

        /**
         * Returns the types that are unioned to form this AnnotatedUnionType.
         *
         * @return the types that are unioned to form this AnnotatedUnionType
         */
        public List<AnnotatedDeclaredType> getAlternatives() {
            if (alternatives == null) {
                List<? extends TypeMirror> ualts = ((UnionType) underlyingType).getAlternatives();
                List<AnnotatedDeclaredType> res =
                        CollectionsPlume.mapList(
                                (TypeMirror alt) ->
                                        (AnnotatedDeclaredType)
                                                createType(alt, atypeFactory, false),
                                ualts);
                // As if the alternatives had existed when this type was annotated.
                for (AnnotatedDeclaredType alternative : res) {
                    alternative.addAnnotations(getAnnotationsField());
                }
                alternatives = Collections.unmodifiableList(res);
                freezeLazyComponents(alternatives);
            }
            return alternatives;
        }

        @Override
        void freezeComponents() {
            freezeLazyComponents(alternatives);
        }
    }

    /**
     * This method returns a list of AnnotatedTypeMirrors where the Java type of each ATM is an
     * immediate supertype (class or interface) of the Java type of this. The interface types, if
     * any, appear at the end of the list. If the directSuperType has type arguments, then the
     * annotations on those type arguments are taken with proper translation from the declaration of
     * the Java type of this.
     *
     * <p>For example,
     *
     * <pre>
     * {@code class B<T> { ... } }
     * {@code class A extends B<@NonNull String> { ... } }
     * {@code @Nullable A a;}
     * </pre>
     *
     * The direct supertype of the ATM {@code @Nullable A} is {@code @Nullable B<@NonNull String>}.
     *
     * <p>An example with more complex type arguments:
     *
     * <pre>
     * {@code class D<Q,R> { ... } }
     * {@code class A<T,S> extends D<S,T> { ... } }
     * {@code @Nullable A<@NonNull String, @NonNull Object> a;}
     * </pre>
     *
     * The direct supertype of the ATM {@code @Nullable A<@NonNull String, @NonNull Object>} is
     * {@code @Nullable B<@NonNull Object, @NonNull String>}.
     *
     * <p>An example with more than one direct supertype:
     *
     * <pre>
     * {@code class B<T> implements List<Integer> { ... } }
     * {@code class A extends B<@NonNull String> implements List<Integer> { ... } }
     * {@code @Nullable A a;}
     * </pre>
     *
     * The direct supertypes of the ATM {@code @Nullable A} are {@code @Nullable B <@NonNull
     * String>} and {@code @Nullable List<@NonNull Integer>}.
     *
     * @return the immediate supertypes of this
     * @see Types#directSupertypes(TypeMirror)
     */
    public List<? extends AnnotatedTypeMirror> directSupertypes() {
        return SupertypeFinder.directSupertypes(this);
    }

    /** An ERROR TypeKind was found. */
    @SuppressWarnings("serial")
    public static class ErrorTypeKindException extends Error {

        /**
         * Creates an ErrorTypeKindException.
         *
         * @param format format string
         * @param args arguments to the format string
         */
        @FormatMethod
        public ErrorTypeKindException(String format, Object... args) {
            super(String.format(format, args));
        }
    }
}
