package org.checkerframework.framework.util;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.InstanceOfTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.SwitchTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.tools.javac.code.Attribute;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Type;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.CanonicalName;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedUnionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.AsSuperVisitor;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.SyntheticArrays;
import org.checkerframework.framework.util.typeinference8.InferenceResult;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TreeUtils.MemberReferenceKind;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.DeconstructionPatternUtils;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.PatternCaseLabelUtils;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.SwitchExpressionUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.StringsPlume;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/**
 * Utility methods for operating on {@code AnnotatedTypeMirror}. This class mimics the class {@link
 * Types}.
 */
public class AnnotatedTypes {
    /** Class cannot be instantiated. */
    private AnnotatedTypes() {
        throw new AssertionError("Class AnnotatedTypes cannot be instantiated.");
    }

    /**
     * Returns the innermost of {@code type} and its enclosing types whose erasure is a subtype of
     * the erasure of {@code supertype}, or null if there is none or {@code type} is null. For
     * example, applied to the type of {@code this} and the class that encloses an inner class, it
     * gives the type of the enclosing instance of the inner class when it is created without an
     * explicit enclosing instance (JLS 15.9.2).
     *
     * @param type a type, typically the type of {@code this}, or null
     * @param supertype a class or interface type
     * @param types the type utilities
     * @return the innermost of {@code type} and its enclosing types that is a subtype of {@code
     *     supertype}, or null if there is none
     */
    public static @Nullable AnnotatedDeclaredType innermostEnclosingSubtype(
            @Nullable AnnotatedDeclaredType type, TypeMirror supertype, Types types) {
        AnnotatedDeclaredType result = type;
        while (result != null
                && !TypesUtils.isErasedSubtype(result.getUnderlyingType(), supertype, types)) {
            result = result.getEnclosingType();
        }
        return result;
    }

    /**
     * Returns {@code type} or its enclosing type, at any depth, whose class is {@code classElt}, or
     * null if there is none or {@code type} is null.
     *
     * @param type a type, or null
     * @param classElt a class
     * @return {@code type} or its enclosing type whose class is {@code classElt}, or null if there
     *     is none
     */
    public static @Nullable AnnotatedDeclaredType enclosingTypeOfClass(
            @Nullable AnnotatedDeclaredType type, TypeElement classElt) {
        AnnotatedDeclaredType result = type;
        while (result != null && !result.getUnderlyingType().asElement().equals(classElt)) {
            result = result.getEnclosingType();
        }
        return result;
    }

    /**
     * Copies annotations from {@code type} to a copy of {@code superType} where the type variables
     * of {@code superType} have been substituted. How the annotations are copied depends on the
     * kinds of AnnotatedTypeMirrors given. Generally, if {@code type} and {@code superType} are
     * both declared types, asSuper is called recursively on the direct super types, see {@link
     * AnnotatedTypeMirror#directSupertypes()}, of {@code type} until {@code type}'s erased Java
     * type is the same as {@code superType}'s erased super type. Then {@code type is returned}. For
     * compound types, asSuper is called recursively on components.
     *
     * <p>Preconditions:<br>
     * {@code superType} may have annotations, but they are ignored. <br>
     * {@code type} may not be an instanceof AnnotatedNullType, because if {@code superType} is a
     * compound type, the annotations on the component types are undefined.<br>
     * The underlying {@code type} (ie the Java type) of {@code type} should be a subtype (or the
     * same type) of the underlying type of {@code superType}. Except for these cases:
     *
     * <ul>
     *   <li>If {@code type} is a primitive, then the boxed type of {@code type} must be subtype of
     *       {@code superType}.
     *   <li>If {@code superType} is a primitive, then {@code type} must be convertible to {@code
     *       superType}.
     *   <li>If {@code superType} is a type variable or wildcard without a lower bound, then {@code
     *       type} must be a subtype of the upper bound of {@code superType}. (This relaxed rule is
     *       used during type argument inference where the type variable or wildcard is the type
     *       argument that was inferred.)
     *   <li>If {@code superType} is a wildcard with a lower bound, then {@code type} must be a
     *       subtype of the lower bound of {@code superType}.
     * </ul>
     *
     * <p>Postconditions: {@code type} and {@code superType} are not modified.
     *
     * @param <T> the type of {@code superType}
     * @param atypeFactory {@link AnnotatedTypeFactory}
     * @param type type from which to copy annotations
     * @param superType a type whose erased Java type is a supertype of {@code type}'s erased Java
     *     type
     * @return {@code superType} with annotations copied from {@code type} and type variables
     *     substituted from {@code type}
     */
    public static <T extends AnnotatedTypeMirror> T asSuper(
            AnnotatedTypeFactory atypeFactory, AnnotatedTypeMirror type, T superType) {
        return AsSuperVisitor.of(atypeFactory).asSuper(type, superType);
    }

    /**
     * Calls asSuper and casts the result to the same type as the input supertype.
     *
     * @param <T> the type of supertype and return type
     * @param atypeFactory the type factory
     * @param subtype subtype to be transformed to supertype
     * @param supertype supertype that subtype is transformed to
     * @return subtype as an instance of supertype
     */
    @SuppressWarnings({
        // The cast type has the qualifiers of the operand, which T need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    public static <T extends AnnotatedTypeMirror> T castedAsSuper(
            AnnotatedTypeFactory atypeFactory, AnnotatedTypeMirror subtype, T supertype) {
        Types types = atypeFactory.getProcessingEnv().getTypeUtils();

        if (subtype.getKind() == TypeKind.NULL) {
            // Make a copy of the supertype so that if supertype is a composite type, the
            // returned type will be fully annotated.  (For example, if sub is @C null and super is
            // @A List<@B String>, then the returned type is @C List<@B String>.)
            @SuppressWarnings("unchecked")
            T copy = (T) supertype.deepCopy();
            copy.replaceAnnotations(subtype.getAnnotations());
            return copy;
        }

        Elements elements = atypeFactory.getProcessingEnv().getElementUtils();
        if (supertype != null
                && AnnotatedTypes.isEnum(supertype)
                && AnnotatedTypes.isDeclarationOfJavaLangEnum(types, elements, supertype)) {
            // Don't return the asSuper result because it causes an infinite loop.
            @SuppressWarnings("unchecked")
            T result = (T) supertype.deepCopy();
            return result;
        }

        T asSuperType = AnnotatedTypes.asSuper(atypeFactory, subtype, supertype);

        fixUpRawTypes(subtype, asSuperType, supertype, types);

        return asSuperType;
    }

    /**
     * Some times we create type arguments for types that were raw. When we do an asSuper we lose
     * these arguments. If in the converted type (i.e. the subtype as super) is missing type
     * arguments AND those type arguments should come from the original subtype's type arguments
     * then we copy the original type arguments to the converted type. e.g. We have a type W, that
     * "wasRaw" {@code ArrayList<? extends Object>} When W is converted to type A, List, using
     * asSuper it no longer has its type argument. But since the type argument to List should be the
     * same as that to ArrayList we copy over the type argument of W to A. A becomes {@code List<?
     * extends Object>}
     *
     * @param originalSubtype the subtype before being converted by asSuper
     * @param asSuperType he subtype after being converted by asSuper
     * @param supertype the supertype for which asSuperType should have the same underlying type
     * @param types the types utility
     */
    private static void fixUpRawTypes(
            AnnotatedTypeMirror originalSubtype,
            AnnotatedTypeMirror asSuperType,
            AnnotatedTypeMirror supertype,
            Types types) {
        if (asSuperType == null
                || asSuperType.getKind() != TypeKind.DECLARED
                || originalSubtype.getKind() != TypeKind.DECLARED) {
            return;
        }

        AnnotatedDeclaredType declaredAsSuper = (AnnotatedDeclaredType) asSuperType;
        AnnotatedDeclaredType declaredSubtype = (AnnotatedDeclaredType) originalSubtype;

        if (!declaredAsSuper.isUnderlyingTypeRaw()
                || !declaredAsSuper.getTypeArguments().isEmpty()
                || declaredSubtype.getTypeArguments().isEmpty()) {
            return;
        }

        Set<Pair<Integer, Integer>> typeArgMap =
                TypeArgumentMapper.mapTypeArgumentIndices(
                        (TypeElement) declaredSubtype.getUnderlyingType().asElement(),
                        (TypeElement) declaredAsSuper.getUnderlyingType().asElement(),
                        types);

        if (typeArgMap.size() != declaredSubtype.getTypeArguments().size()) {
            return;
        }

        List<Pair<Integer, Integer>> orderedByDestination = new ArrayList<>(typeArgMap);
        orderedByDestination.sort(Comparator.comparingInt(o -> o.second));

        if (typeArgMap.size() == ((AnnotatedDeclaredType) supertype).getTypeArguments().size()) {
            List<? extends AnnotatedTypeMirror> subTypeArgs = declaredSubtype.getTypeArguments();
            List<AnnotatedTypeMirror> newTypeArgs =
                    CollectionsPlume.mapList(
                            mapping -> subTypeArgs.get(mapping.first).deepCopy(),
                            orderedByDestination);
            declaredAsSuper.setTypeArguments(newTypeArgs);
        } else {
            declaredAsSuper.setTypeArguments(Collections.emptyList());
        }
    }

    /**
     * Returns the result of calling {@link #asSuper(AnnotatedTypeFactory, AnnotatedTypeMirror,
     * AnnotatedTypeMirror)} on {@code type} and {@code superType} or an enclosing type of {@code
     * type}.
     *
     * <p>If the underlying type of {@code type} is a subtype of the underlying type of {@code
     * superType}, then this method returns the result of calling {@code asSuper(atypeFactory, type,
     * superType)}.
     *
     * <p>Otherwise, if the underlying type of an enclosing type of {@code type} is a subtype of the
     * underlying type of {@code superType}, then this method returns the result of calling {@code
     * asSuper} on the innermost such enclosing type and {@code superType}.
     *
     * <p>Otherwise, returns {@code superType} itself.
     *
     * @param types types utils
     * @param atypeFactory the type factory
     * @param type a type
     * @param superType a supertype of {@code type} or a supertype of an enclosing type of {@code
     *     type}
     * @return {@code type} or an enclosing type of {@code type} as {@code superType}, or {@code
     *     superType} if there is none
     */
    private static AnnotatedTypeMirror asOuterSuper(
            Types types,
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror type,
            AnnotatedTypeMirror superType) {
        if (type.getKind() == TypeKind.DECLARED) {
            AnnotatedDeclaredType dt =
                    innermostEnclosingSubtype(
                            (AnnotatedDeclaredType) type, superType.getUnderlyingType(), types);
            if (dt == null) {
                // TODO: work around a failure in guava that happens without this hack.
                // throw new BugInCF(
                //         "Enclosing type not found: type: %s supertype: %s", type, superType);
                return superType;
            }
            return asSuper(atypeFactory, dt, superType);
        }
        return asSuper(atypeFactory, type, superType);
    }

    /**
     * Specialization of {@link #asMemberOf(Types, AnnotatedTypeFactory, AnnotatedTypeMirror,
     * Element)} with more precise return type.
     *
     * @see #asMemberOf(Types, AnnotatedTypeFactory, AnnotatedTypeMirror, Element)
     * @param types the Types instance to use
     * @param atypeFactory the type factory to use
     * @param t the receiver type
     * @param elem the element that should be viewed as member of t
     * @return the type of elem as member of t
     */
    public static AnnotatedExecutableType asMemberOf(
            Types types,
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror t,
            ExecutableElement elem) {
        return (AnnotatedExecutableType) asMemberOf(types, atypeFactory, t, (Element) elem);
    }

    /**
     * Specialization of {@link #asMemberOf(Types, AnnotatedTypeFactory, AnnotatedTypeMirror,
     * Element, AnnotatedTypeMirror)} with more precise return type.
     *
     * @see #asMemberOf(Types, AnnotatedTypeFactory, AnnotatedTypeMirror, Element,
     *     AnnotatedTypeMirror)
     * @param types the Types instance to use
     * @param atypeFactory the type factory to use
     * @param t the receiver type
     * @param elem the element that should be viewed as member of t
     * @param type unsubstituted type of member
     * @return the type of member as member of {@code t}, with initial type memberType; can be an
     *     alias to memberType
     */
    public static AnnotatedExecutableType asMemberOf(
            Types types,
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror t,
            ExecutableElement elem,
            AnnotatedExecutableType type) {
        return (AnnotatedExecutableType) asMemberOf(types, atypeFactory, t, (Element) elem, type);
    }

    /**
     * Returns the type of an element when that element is viewed as a member of, or otherwise
     * directly contained by, a given type.
     *
     * <p>For example, when viewed as a member of the parameterized type {@code Set<@NonNull
     * String>}, the {@code Set.add} method is an {@code ExecutableType} whose parameter is of type
     * {@code @NonNull String}.
     *
     * <p>Before returning the result, this method adjusts it by calling {@link
     * AnnotatedTypeFactory#postAsMemberOf(AnnotatedTypeMirror, AnnotatedTypeMirror, Element)}.
     *
     * @param types the Types instance to use
     * @param atypeFactory the type factory to use
     * @param t the receiver type
     * @param elem the element that should be viewed as member of t
     * @return the type of elem as member of t
     */
    public static AnnotatedTypeMirror asMemberOf(
            Types types, AnnotatedTypeFactory atypeFactory, AnnotatedTypeMirror t, Element elem) {
        AnnotatedTypeMirror memberType = atypeFactory.getAnnotatedType(elem);
        return asMemberOf(types, atypeFactory, t, elem, memberType);
    }

    /**
     * Returns the type of an element when that element is viewed as a member of, or otherwise
     * directly contained by, a given type. An initial type for the member is provided, to allow for
     * earlier changes to the declared type of elem. For example, polymorphic qualifiers must be
     * substituted before type variables are substituted.
     *
     * @param types the Types instance to use
     * @param atypeFactory the type factory to use
     * @param t the receiver type
     * @param elem the element that should be viewed as member of t
     * @param elemType unsubstituted type of elem
     * @return the type of elem as member of t
     * @see #asMemberOf(Types, AnnotatedTypeFactory, AnnotatedTypeMirror, Element)
     */
    public static AnnotatedTypeMirror asMemberOf(
            Types types,
            AnnotatedTypeFactory atypeFactory,
            @Nullable AnnotatedTypeMirror t,
            Element elem,
            AnnotatedTypeMirror elemType) {
        // asMemberOf is only for fields, variables, and methods!
        // Otherwise, simply use fromElement.
        switch (elem.getKind()) {
            case PACKAGE:
            case INSTANCE_INIT:
            case OTHER:
            case STATIC_INIT:
            case TYPE_PARAMETER:
                return elemType;
            default:
                if (t == null || ElementUtils.isStatic(elem)) {
                    return elemType;
                }
                AnnotatedTypeMirror res = asMemberOfImpl(types, atypeFactory, t, elem, elemType);
                atypeFactory.postAsMemberOf(res, t, elem);
                return res;
        }
    }

    /**
     * Helper for {@link AnnotatedTypes#asMemberOf(Types, AnnotatedTypeFactory, AnnotatedTypeMirror,
     * Element)}.
     *
     * @param types the Types instance to use
     * @param atypeFactory the type factory to use
     * @param receiverType the receiver type
     * @param member the element that should be viewed as member of receiverType
     * @param memberType unsubstituted type of member
     * @return the type of member as a member of receiverType; can be an alias to memberType
     */
    private static AnnotatedTypeMirror asMemberOfImpl(
            Types types,
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror receiverType,
            Element member,
            AnnotatedTypeMirror memberType) {
        switch (receiverType.getKind()) {
            case ARRAY:
                // Method references like String[]::clone should have a return type of String[]
                // rather than Object.
                if (SyntheticArrays.isArrayClone(receiverType, member)) {
                    return SyntheticArrays.replaceReturnType(
                            member, (AnnotatedArrayType) receiverType);
                }
                return memberType;
            case TYPEVAR:
                return asMemberOf(
                        types,
                        atypeFactory,
                        atypeFactory.applyCaptureConversion(
                                ((AnnotatedTypeVariable) receiverType).getUpperBound()),
                        member,
                        memberType);
            case WILDCARD:
                if (AnnotatedTypes.isTypeArgOfRawType(receiverType)) {
                    return substituteTypeArgsFromRawTypes(atypeFactory, member, memberType);
                }
                return asMemberOf(
                        types,
                        atypeFactory,
                        ((AnnotatedWildcardType) receiverType).getExtendsBound().deepCopy(),
                        member,
                        memberType);
            case INTERSECTION:
                AnnotatedTypeMirror result = memberType;
                TypeMirror enclosingElementType = member.getEnclosingElement().asType();
                for (AnnotatedTypeMirror bound :
                        ((AnnotatedIntersectionType) receiverType).getBounds()) {
                    if (TypesUtils.isErasedSubtype(
                            bound.getUnderlyingType(), enclosingElementType, types)) {
                        // A member of an intersection type with a raw bound is erased, as a
                        // member of the raw type is.
                        if (bound.getKind() == TypeKind.DECLARED
                                && isRawCall(
                                        (AnnotatedDeclaredType) bound,
                                        member,
                                        types,
                                        atypeFactory.getProcessingEnv())) {
                            return memberType.getErased();
                        }
                        result =
                                substituteTypeVariables(
                                        types,
                                        atypeFactory,
                                        atypeFactory.applyCaptureConversion(bound),
                                        member,
                                        result);
                    }
                }
                return result;
            case UNION:
                return substituteTypeVariables(
                        types, atypeFactory, receiverType, member, memberType);
            case DECLARED:
                AnnotatedDeclaredType receiverTypeDT = (AnnotatedDeclaredType) receiverType;
                if (isRawCall(receiverTypeDT, member, types, atypeFactory.getProcessingEnv())) {
                    return memberType.getErased();
                }
                return substituteTypeVariables(
                        types, atypeFactory, receiverType, member, memberType);
            default:
                throw new BugInCF("asMemberOf called on unexpected type.%nt: %s", receiverType);
        }
    }

    /**
     * Returns true if {@code member}, accessed through {@code receiver}, is a member of a raw type
     * and so has the erasure of its declared type.
     *
     * @param receiver type of the receiver
     * @param member the element of a field, method, or constructor
     * @param types type utilities
     * @param env the processing environment
     * @return true if {@code member}, accessed through {@code receiver}, is a member of a raw type
     */
    private static boolean isRawCall(
            AnnotatedDeclaredType receiver,
            Element member,
            Types types,
            ProcessingEnvironment env) {
        // Section 4.8, "Raw Types".
        // (https://docs.oracle.com/javase/specs/jls/se11/html/jls-4.html#jls-4.8)
        //
        // The type of a constructor (§8.8), instance method (8.4, 9.4), or non-static field
        // (8.3) of a raw type C that is not inherited from its superclasses or superinterfaces
        // is the raw type that corresponds to the erasure of its type in the generic declaration
        // corresponding to C. The superclasses and superinterfaces of a raw type are the erasures
        // of the superclasses and superinterfaces of its generic declaration, so an inherited
        // member is erased, too.
        if (member.getEnclosingElement().equals(receiver.getUnderlyingType().asElement())) {
            return TypesUtils.isRawOrMemberOfRaw(receiver.getUnderlyingType());
        }

        // A member inherited from a raw supertype has the type of the member of that raw type, so
        // it is erased, too. For example, in `class Sub extends Box`, the method `T pick(T)` of
        // `Box<T>` has the type `Object pick(Object)`, also when the receiver is `this`.
        if (!InternalUtils.isInitName(member.getSimpleName())) {
            TypeMirror declaringClassType = member.getEnclosingElement().asType();
            // A class that has no type parameters and is not an inner class of a generic class,
            // such as Object, is never raw.
            if (!TypesUtils.isParameterizedType(declaringClassType)) {
                return false;
            }
            TypeMirror declaringType =
                    TypesUtils.asSuper(receiver.getUnderlyingType(), declaringClassType, env);
            return declaringType != null && TypesUtils.isRawOrMemberOfRaw(declaringType);
        }

        // The below is checking for a super() call where the super type is a raw type.
        // See framework/tests/all-systems/RawSuper.java for an example.
        Element constructorClass = member.getEnclosingElement();
        TypeMirror directSuper = types.directSupertypes(receiver.getUnderlyingType()).get(0);
        while (!constructorClass.equals(TypesUtils.getTypeElement(directSuper))
                && !TypesUtils.isObject(directSuper)) {
            directSuper = types.directSupertypes(directSuper).get(0);
        }
        return TypesUtils.isRawOrMemberOfRaw(directSuper);
    }

    /**
     * Substitute type variables.
     *
     * @param types type utilities
     * @param atypeFactory the type factory
     * @param receiverType the type of the class that contains member (or a subtype of it)
     * @param member a type member, such as a method or field
     * @param memberType the type of {@code member}
     * @return {@code memberType}, substituted
     */
    private static AnnotatedTypeMirror substituteTypeVariables(
            Types types,
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror receiverType,
            Element member,
            AnnotatedTypeMirror memberType) {

        // Basic Algorithm:
        // 1. Find the enclosingClassOfMember of the element
        // 2. Find the base type of enclosingClassOfMember (e.g. type of enclosingClassOfMember as
        //      supertype of passed type)
        // 3. Substitute for type variables if any exist
        TypeElement enclosingClassOfMember = ElementUtils.enclosingTypeElement(member);
        DeclaredType enclosingType = (DeclaredType) enclosingClassOfMember.asType();
        Map<TypeVariable, AnnotatedTypeMirror> mappings = new HashMap<>();

        // The number of classes, from enclosingClassOfMember outwards, up to and including the
        // outermost class that has type parameters.
        int levels = 0;
        int depth = 0;
        for (DeclaredType dt = enclosingType; dt != null; dt = enclosingDeclaredType(dt)) {
            depth++;
            if (!dt.getTypeArguments().isEmpty()) {
                levels = depth;
            }
        }

        // Look for all enclosing types that have type variables
        // and collect type to be substituted for those type variables.
        // As in javac's Types#memberType, the type arguments for the type variables of an outer
        // class come from the enclosing type of the base type that was found for the class
        // nested in it.  Searching from the receiver type again is wrong if an inner class is a
        // subclass of its own outer class.
        AnnotatedTypeMirror outer = receiverType;
        for (int i = 0; i < levels; i++) {
            TypeElement enclosingTypeElement = (TypeElement) enclosingType.asElement();
            if (enclosingTypeElement.getTypeParameters().isEmpty()
                    && outer.getKind() == TypeKind.DECLARED
                    && ((AnnotatedDeclaredType) outer)
                            .getUnderlyingType()
                            .asElement()
                            .equals(enclosingTypeElement)
                    && ((AnnotatedDeclaredType) outer).getEnclosingType() != null) {
                // outer is the class itself, which has no type parameters: its enclosing type is
                // the base for the next level.  This is the common case of a member of a
                // non-generic inner class, such as an iterator, of a generic class.
                outer = ((AnnotatedDeclaredType) outer).getEnclosingType();
                enclosingType = enclosingDeclaredType(enclosingType);
                continue;
            }
            AnnotatedDeclaredType enclosingDecl =
                    atypeFactory.getAnnotatedType(enclosingTypeElement);
            AnnotatedTypeMirror base = asOuterSuper(types, atypeFactory, outer, enclosingDecl);
            if (!enclosingTypeElement.getTypeParameters().isEmpty()) {
                addTypeVarMappings(
                        atypeFactory,
                        receiverType,
                        enclosingDecl,
                        (AnnotatedDeclaredType) base,
                        mappings);
            }
            // asOuterSuper returns its last argument if neither outer nor one of its enclosing
            // types is a subtype of it.  For example, the receiver type of the constructor of an
            // inner class is the type of the enclosing instance.  Then continue the search from
            // the same type.
            @SuppressWarnings("interning:not.interned") // asOuterSuper returns its argument.
            boolean found = base != enclosingDecl;
            if (found) {
                AnnotatedDeclaredType baseEnclosing =
                        base.getKind() == TypeKind.DECLARED
                                ? ((AnnotatedDeclaredType) base).getEnclosingType()
                                : null;
                // Without an enclosing type, search from the receiver type.
                outer = baseEnclosing != null ? baseEnclosing : receiverType;
            }
            enclosingType = enclosingDeclaredType(enclosingType);
        }

        if (!mappings.isEmpty()) {
            memberType = atypeFactory.getTypeVarSubstitutor().substitute(mappings, memberType);
        }

        return memberType;
    }

    /**
     * Returns the enclosing type of {@code type} if it is a declared type.
     *
     * @param type a declared type
     * @return the enclosing type of {@code type}, or null if it is not a declared type
     */
    private static @Nullable DeclaredType enclosingDeclaredType(DeclaredType type) {
        TypeMirror enclosing = type.getEnclosingType();
        return enclosing != null && enclosing.getKind() == TypeKind.DECLARED
                ? (DeclaredType) enclosing
                : null;
    }

    /**
     * Adds mappings from the type parameters of {@code enclosingType} to the type arguments of
     * {@code base}.
     *
     * @param atypeFactory the type factory
     * @param t the receiver type; used only for error messages
     * @param enclosingType the declaration type of a class that encloses the member
     * @param base the receiver type or one of its enclosing types, as {@code enclosingType}
     * @param mappings the mappings to add to
     */
    private static void addTypeVarMappings(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror t,
            AnnotatedDeclaredType enclosingType,
            AnnotatedDeclaredType base,
            Map<TypeVariable, AnnotatedTypeMirror> mappings) {
        base = (AnnotatedDeclaredType) atypeFactory.applyCaptureConversion(base);

        List<AnnotatedTypeVariable> ownerParams =
                new ArrayList<>(enclosingType.getTypeArguments().size());
        for (AnnotatedTypeMirror typeParam : enclosingType.getTypeArguments()) {
            if (typeParam.getKind() != TypeKind.TYPEVAR) {
                throw new BugInCF(
                        StringsPlume.joinLines(
                                "Type arguments of a declaration should be type variables.",
                                "  enclosingClassOfElem="
                                        + enclosingType.getUnderlyingType().asElement(),
                                "  enclosingType=" + enclosingType,
                                "  typeMirror=" + t));
            }
            ownerParams.add((AnnotatedTypeVariable) typeParam);
        }

        List<AnnotatedTypeMirror> baseParams = base.getTypeArguments();
        if (ownerParams.size() != baseParams.size() && !base.isUnderlyingTypeRaw()) {
            throw new BugInCF(
                    StringsPlume.joinLines(
                            "Unexpected number of parameters.",
                            "enclosingType=" + enclosingType,
                            "baseType=" + base));
        }
        if (!ownerParams.isEmpty() && baseParams.isEmpty() && base.isUnderlyingTypeRaw()) {
            // If base type was raw and the type arguments are missing, set them to the erased
            // type of the type variable (which is the erased type of the upper bound).
            baseParams = CollectionsPlume.mapList(AnnotatedTypeVariable::getErased, ownerParams);
        }

        for (int i = 0; i < ownerParams.size(); ++i) {
            mappings.put(ownerParams.get(i).getUnderlyingType(), baseParams.get(i).asUse());
        }
    }

    /**
     * Substitutes type arguments from raw types for type variables in {@code memberType}.
     *
     * @param atypeFactory the type factory
     * @param member the element with type {@code memberType}; used to obtain the enclosing type
     * @param memberType the type to side-effect
     * @return memberType, with type arguments substituted for type variables
     */
    private static AnnotatedTypeMirror substituteTypeArgsFromRawTypes(
            AnnotatedTypeFactory atypeFactory, Element member, AnnotatedTypeMirror memberType) {
        TypeElement enclosingClassOfMember = ElementUtils.enclosingTypeElement(member);
        Map<TypeVariable, AnnotatedTypeMirror> mappings = new HashMap<>();

        while (enclosingClassOfMember != null) {
            if (!enclosingClassOfMember.getTypeParameters().isEmpty()) {
                AnnotatedDeclaredType enclosingType =
                        atypeFactory.getAnnotatedType(enclosingClassOfMember);
                AnnotatedDeclaredType erasedEnclosingType =
                        atypeFactory.getAnnotatedType(enclosingClassOfMember);
                List<AnnotatedTypeMirror> typeArguments = enclosingType.getTypeArguments();
                for (int i = 0; i < typeArguments.size(); i++) {
                    AnnotatedTypeMirror type = typeArguments.get(i);
                    AnnotatedTypeMirror enclosedTypeArg =
                            erasedEnclosingType.getTypeArguments().get(i);
                    AnnotatedTypeVariable typeParameter = (AnnotatedTypeVariable) type;
                    mappings.put(typeParameter.getUnderlyingType(), enclosedTypeArg);
                }
            }
            enclosingClassOfMember =
                    ElementUtils.enclosingTypeElement(enclosingClassOfMember.getEnclosingElement());
        }

        if (!mappings.isEmpty()) {
            return atypeFactory.getTypeVarSubstitutor().substitute(mappings, memberType);
        }

        return memberType;
    }

    /**
     * If {@code bindingVariable} is the variable of a type pattern that is nested in a record
     * pattern and that matches null, returns the type of the record component that the pattern is
     * matched against. Otherwise, returns null.
     *
     * <p>A nested type pattern that is unconditional for the type of its record component, such as
     * {@code String b} or {@code var b} for a component of type {@code String}, matches every value
     * of the component, including null (JLS 14.30.1 and 14.30.2). A nested type pattern that is not
     * unconditional, and a type pattern that is not nested in a record pattern, does not match
     * null.
     *
     * <p>If the record pattern does not write the record's type arguments, as in {@code o
     * instanceof Box(String s)}, they are inferred from the type of the value that the record
     * pattern is matched against (JLS 18.5.5), and so is the component type returned here.
     *
     * @param atypeFactory the type factory
     * @param bindingVariable the declaration of a variable
     * @return the type of the record component that {@code bindingVariable} is bound to, if the
     *     pattern that declares it matches null; otherwise null
     */
    public static @Nullable AnnotatedTypeMirror getNullMatchingComponentType(
            AnnotatedTypeFactory atypeFactory, VariableTree bindingVariable) {
        TreePath bindingPatternPath = bindingPatternPath(atypeFactory, bindingVariable);
        if (bindingPatternPath == null) {
            return null;
        }
        ExecutableElement accessor = recordComponentAccessor(bindingPatternPath);
        if (accessor == null) {
            return null;
        }

        // The pattern is unconditional if the erasure of the component type is a subtype of the
        // erasure of the pattern type (JLS 14.30.3).  A "var" pattern has the component type.
        Types types = atypeFactory.types;
        DeclaredType recordTM =
                (DeclaredType) TreeUtils.typeOf(bindingPatternPath.getParentPath().getLeaf());
        TypeMirror componentTM =
                ((ExecutableType) types.asMemberOf(recordTM, accessor)).getReturnType();
        TypeMirror patternTM = TreeUtils.typeOf(bindingVariable);
        if (!TypesUtils.isErasedSubtype(componentTM, patternTM, types)) {
            return null;
        }
        return recordComponentType(atypeFactory, bindingPatternPath, accessor, null);
    }

    /**
     * If {@code bindingVariable} is the variable of a type pattern that is nested in a record
     * pattern, returns the type of the record component that the pattern is matched against,
     * whether or not the pattern matches null. Otherwise, returns null.
     *
     * <p>If the record pattern does not write the record's type arguments, as in {@code o
     * instanceof Box(String s)}, they are inferred from the type of the value that the record
     * pattern is matched against (JLS 18.5.5), and so is the component type returned here.
     *
     * @param atypeFactory the type factory
     * @param bindingVariable the declaration of a variable
     * @return the type of the record component that {@code bindingVariable} is bound to, if the
     *     pattern that declares it is nested in a record pattern; otherwise null
     * @see #getNullMatchingComponentType
     */
    public static @Nullable AnnotatedTypeMirror getRecordComponentType(
            AnnotatedTypeFactory atypeFactory, VariableTree bindingVariable) {
        return getRecordComponentType(atypeFactory, bindingVariable, null);
    }

    /**
     * Like {@link #getRecordComponentType(AnnotatedTypeFactory, VariableTree)}, but uses {@code
     * operandType} as the type of the operand of the {@code instanceof}, or the selector of the
     * {@code switch}, against which the outermost pattern is matched, instead of computing it.
     *
     * @param atypeFactory the type factory
     * @param bindingVariable the declaration of a variable
     * @param operandType the type of the operand of the {@code instanceof} or the selector of the
     *     {@code switch} that contains {@code bindingVariable}, or null to compute it
     * @return the type of the record component that {@code bindingVariable} is bound to, if the
     *     pattern that declares it is nested in a record pattern; otherwise null
     */
    public static @Nullable AnnotatedTypeMirror getRecordComponentType(
            AnnotatedTypeFactory atypeFactory,
            VariableTree bindingVariable,
            @Nullable AnnotatedTypeMirror operandType) {
        TreePath bindingPatternPath = bindingPatternPath(atypeFactory, bindingVariable);
        if (bindingPatternPath == null) {
            return null;
        }
        ExecutableElement accessor = recordComponentAccessor(bindingPatternPath);
        if (accessor == null) {
            return null;
        }
        return recordComponentType(atypeFactory, bindingPatternPath, accessor, operandType);
    }

    /**
     * If {@code bindingVariable} is the variable of a type pattern, returns the path to that type
     * pattern. Otherwise, returns null.
     *
     * @param atypeFactory the type factory
     * @param bindingVariable the declaration of a variable
     * @return the path to the type pattern that declares {@code bindingVariable}, or null
     */
    private static @Nullable TreePath bindingPatternPath(
            AnnotatedTypeFactory atypeFactory, VariableTree bindingVariable) {
        Element varElt = TreeUtils.elementFromDeclaration(bindingVariable);
        if (varElt == null || !ElementUtils.isBindingVariable(varElt)) {
            return null;
        }
        TreePath path = atypeFactory.getPath(bindingVariable);
        if (path == null
                || path.getParentPath() == null
                || !TreeUtils.isBindingPatternTree(path.getParentPath().getLeaf())) {
            return null;
        }
        return path.getParentPath();
    }

    /**
     * If {@code nestedPatternPath} leads to a pattern that is nested in a record pattern, returns
     * the accessor of the record component that the pattern is matched against. Otherwise, returns
     * null.
     *
     * @param nestedPatternPath the path to a pattern
     * @return the accessor of the record component that the pattern is matched against, or null
     */
    private static @Nullable ExecutableElement recordComponentAccessor(TreePath nestedPatternPath) {
        TreePath recordPatternPath = nestedPatternPath.getParentPath();
        if (recordPatternPath == null
                || !TreeUtils.isDeconstructionPatternTree(recordPatternPath.getLeaf())) {
            return null;
        }
        Tree recordPattern = recordPatternPath.getLeaf();
        Tree nestedPattern = nestedPatternPath.getLeaf();
        List<? extends Tree> nestedPatterns =
                DeconstructionPatternUtils.getNestedPatterns(recordPattern);
        int index = -1;
        for (int i = 0; i < nestedPatterns.size(); i++) {
            @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
            boolean found = nestedPatterns.get(i) == nestedPattern;
            if (found) {
                index = i;
                break;
            }
        }
        TypeMirror recordTM = TreeUtils.typeOf(recordPattern);
        if (index < 0 || recordTM.getKind() != TypeKind.DECLARED) {
            return null;
        }
        TypeElement recordElt = (TypeElement) ((DeclaredType) recordTM).asElement();
        List<? extends Element> components = ElementUtils.getRecordComponents(recordElt);
        if (index >= components.size()) {
            return null;
        }
        return ElementUtils.getRecordAccessor(recordElt, components.get(index).getSimpleName());
    }

    /**
     * Returns the type of the record component, whose accessor is {@code accessor}, that the
     * pattern at {@code nestedPatternPath} is matched against. Its dependent type annotations are
     * viewpoint-adapted to the pattern.
     *
     * @param atypeFactory the type factory
     * @param nestedPatternPath the path to a pattern that is nested in a record pattern
     * @param accessor the accessor of the record component that the pattern is matched against
     * @param operandType the type of the operand or selector that the outermost pattern is matched
     *     against, or null to compute it
     * @return the type of the record component
     */
    private static AnnotatedTypeMirror recordComponentType(
            AnnotatedTypeFactory atypeFactory,
            TreePath nestedPatternPath,
            ExecutableElement accessor,
            @Nullable AnnotatedTypeMirror operandType) {
        AnnotatedTypeMirror recordType =
                recordPatternType(atypeFactory, nestedPatternPath.getParentPath(), operandType);
        AnnotatedTypeMirror componentType =
                asMemberOf(atypeFactory.types, atypeFactory, recordType, accessor).getReturnType();
        if (atypeFactory instanceof GenericAnnotatedTypeFactory) {
            ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) atypeFactory)
                    .getDependentTypesHelper()
                    .atRecordPattern(componentType, accessor, nestedPatternPath.getParentPath());
        }
        return componentType;
    }

    /**
     * Returns the type of the record that the record pattern at {@code recordPatternPath}
     * deconstructs. If the pattern does not write the type arguments of a generic record, they are
     * taken from the type of the value that the pattern is matched against, from which javac infers
     * them (JLS 18.5.5). If the pattern writes them, only their qualifiers are taken from that
     * type, as far as {@link #qualifiedTypeArgument} can determine them; otherwise, they are the
     * default qualifiers. The written type arguments say nothing about qualifiers, because javac
     * does not permit annotations in the type of a record pattern. The type of the value may be a
     * subtype of the record or, as described at {@link #recordTypeFromSupertype}, a supertype.
     *
     * @param atypeFactory the type factory
     * @param recordPatternPath the path to a record pattern
     * @param operandType the type of the operand or selector that the outermost pattern is matched
     *     against, or null to compute it
     * @return the type of the record that the record pattern deconstructs
     */
    private static AnnotatedTypeMirror recordPatternType(
            AnnotatedTypeFactory atypeFactory,
            TreePath recordPatternPath,
            @Nullable AnnotatedTypeMirror operandType) {
        Tree recordPattern = recordPatternPath.getLeaf();
        Tree deconstructor = DeconstructionPatternUtils.getDeconstructor(recordPattern);
        AnnotatedTypeMirror writtenType = atypeFactory.getAnnotatedTypeFromTypeTree(deconstructor);
        TypeMirror recordTM = TreeUtils.typeOf(recordPattern);
        if (recordTM.getKind() != TypeKind.DECLARED
                || ((TypeElement) ((DeclaredType) recordTM).asElement())
                        .getTypeParameters()
                        .isEmpty()) {
            return writtenType;
        }
        AnnotatedTypeMirror matchedType = matchedType(atypeFactory, recordPatternPath, operandType);
        if (matchedType == null) {
            return writtenType;
        }
        Types types = atypeFactory.types;
        // Written type arguments can differ from those of matchedType, as in the pattern
        // Box<? extends Number>(var n) for a value of type Box<Integer>.
        if (!(deconstructor instanceof ParameterizedTypeTree)
                && TypesUtils.isErasedSubtype(matchedType.getUnderlyingType(), recordTM, types)) {
            AnnotatedTypeMirror recordType =
                    AnnotatedTypeMirror.createType(recordTM, atypeFactory, false);
            return asSuper(atypeFactory, matchedType, recordType);
        }
        AnnotatedTypeMirror inferredType =
                recordTypeFromSupertype(
                        atypeFactory,
                        (TypeElement) ((DeclaredType) recordTM).asElement(),
                        matchedType,
                        writtenType);
        return inferredType == null ? writtenType : inferredType;
    }

    /**
     * Returns the type of a generic record that a record pattern deconstructs, if {@code
     * matchedType}, the type of the value that the pattern is matched against, is the parameterized
     * record or a parameterized supertype of it, a type variable or wildcard whose upper bound is
     * one, or an intersection type with such bounds; otherwise, or if it does not change {@code
     * javacType}, returns null.
     *
     * <p>The result has the Java type that the pattern writes or that javac inferred, {@code
     * javacType}, whose type arguments have defaulted qualifiers. The qualifiers of a type argument
     * are taken from {@code matchedType} if the record passes the type parameter unchanged as type
     * arguments of the supertype, as {@code T} in {@code record L<T>(T v) implements S<T>}, and
     * those type arguments of {@code matchedType} have the Java type of {@code javacType}: for a
     * value of type {@code S<@Nullable String>}, the record type is {@code L<@Nullable String>}.
     * See {@link #qualifiedTypeArgument} for the details. Any other type argument keeps its
     * defaulted qualifiers.
     *
     * <p>For an intersection type, every bound that is a parameterized supertype of the record
     * contributes type arguments, which are combined as for a type parameter that the record passes
     * more than once: for {@code A<? extends @Nullable String> & B<? extends @NonNull String>} and
     * {@code record Duo<T>(T v) implements A<T>, B<T>}, the type argument is {@code ?
     * extends @NonNull String}, independently of the order of the bounds. Other bounds, as {@code
     * Object} or a non-generic interface, are ignored.
     *
     * @param atypeFactory the type factory
     * @param recordElt a generic record
     * @param matchedType the type of the value that a record pattern for {@code recordElt} is
     *     matched against
     * @param javacType the type of the record with the type arguments that are written or that
     *     javac inferred
     * @return the type of the record with the qualifiers of {@code matchedType}, or null
     */
    private static @Nullable AnnotatedTypeMirror recordTypeFromSupertype(
            AnnotatedTypeFactory atypeFactory,
            TypeElement recordElt,
            AnnotatedTypeMirror matchedType,
            AnnotatedTypeMirror javacType) {
        if (javacType.getKind() != TypeKind.DECLARED) {
            return null;
        }
        // A value of a type variable or wildcard type is a value of its upper bound, and a value of
        // an intersection type is a value of each of its bounds. Each of these that is a
        // parameterized supertype of the record constrains its type arguments.
        List<AnnotatedTypeMirror> candidates = new ArrayList<>();
        Deque<AnnotatedTypeMirror> worklist = new ArrayDeque<>();
        worklist.push(matchedType);
        while (!worklist.isEmpty()) {
            AnnotatedTypeMirror type = worklist.pop();
            switch (type.getKind()) {
                case TYPEVAR:
                    worklist.push(((AnnotatedTypeVariable) type).getUpperBound());
                    break;
                case WILDCARD:
                    worklist.push(((AnnotatedWildcardType) type).getExtendsBound());
                    break;
                case INTERSECTION:
                    for (AnnotatedTypeMirror bound :
                            ((AnnotatedIntersectionType) type).getBounds()) {
                        worklist.push(bound);
                    }
                    break;
                default:
                    candidates.add(type);
            }
        }
        AnnotatedDeclaredType recordDecl = atypeFactory.getAnnotatedType(recordElt);
        List<AnnotatedTypeMirror> superArgs = new ArrayList<>();
        List<AnnotatedTypeMirror> matchedArgs = new ArrayList<>();
        for (AnnotatedTypeMirror candidate : candidates) {
            if (candidate.getKind() != TypeKind.DECLARED
                    || ((AnnotatedDeclaredType) candidate).isUnderlyingTypeRaw()
                    || !TypesUtils.isErasedSubtype(
                            recordElt.asType(),
                            candidate.getUnderlyingType(),
                            atypeFactory.types)) {
                continue;
            }
            AnnotatedDeclaredType matched = (AnnotatedDeclaredType) candidate;
            List<AnnotatedTypeMirror> args =
                    asSuper(atypeFactory, recordDecl, matched).getTypeArguments();
            if (args.size() != matched.getTypeArguments().size()) {
                return null;
            }
            superArgs.addAll(args);
            matchedArgs.addAll(matched.getTypeArguments());
        }
        AnnotatedDeclaredType result = (AnnotatedDeclaredType) javacType.deepCopy();
        List<AnnotatedTypeMirror> resultArgs = new ArrayList<>(result.getTypeArguments());
        List<AnnotatedTypeMirror> declArgs = recordDecl.getTypeArguments();
        if (resultArgs.size() != declArgs.size()) {
            return null;
        }
        boolean changed = false;
        for (int p = 0; p < declArgs.size(); p++) {
            TypeMirror typeParam = declArgs.get(p).getUnderlyingType();
            List<AnnotatedTypeMirror> constraints = new ArrayList<>();
            for (int i = 0; i < superArgs.size(); i++) {
                AnnotatedTypeMirror superArg = superArgs.get(i);
                if (superArg.getKind() == TypeKind.TYPEVAR
                        && superArg.getAnnotations().isEmpty()
                        && atypeFactory.types.isSameType(superArg.getUnderlyingType(), typeParam)) {
                    constraints.add(matchedArgs.get(i));
                }
            }
            if (constraints.isEmpty()) {
                continue;
            }
            AnnotatedTypeMirror arg =
                    qualifiedTypeArgument(
                            atypeFactory,
                            resultArgs.get(p),
                            constraints,
                            ((AnnotatedTypeVariable) declArgs.get(p)).getUpperBound());
            if (arg != null) {
                resultArgs.set(p, arg);
                changed = true;
            }
        }
        if (!changed) {
            return null;
        }
        result.setTypeArguments(resultArgs);
        return result;
    }

    /**
     * Returns the type argument {@code javacArg}, which is written or which javac inferred for a
     * type parameter of a record and which has defaulted qualifiers, with the qualifiers of {@code
     * constraints}, the type arguments of the matched type for which the record passes that type
     * parameter; or null if they cannot be combined.
     *
     * <ul>
     *   <li>If {@code javacArg} is not a wildcard, the constraints must all be equal, have the Java
     *       type of {@code javacArg}, and be a subtype of {@code paramBound} (only in their primary
     *       qualifiers if the Java type of {@code paramBound} refers to type parameters of the
     *       record); the result is that constraint. A constraint outside the bound, as
     *       {@code @Nullable String} for {@code record Some<T extends Object>(T v) implements
     *       Opt<T>} or {@code List<@Nullable String>} for {@code record G<T extends List<String>>},
     *       can only be matched by a value that is not such a record, so javac's type is kept.
     *   <li>If {@code javacArg} is a wildcard without a lower bound, every constraint must be such
     *       a wildcard, the capture of one, or a type, which is its own upper bound. The upper
     *       bounds of the constraints, viewed as the class of the upper bound of {@code javacArg},
     *       must have its Java type, except for their type arguments; see {@link #withJavaTypeOf}.
     *       The result is {@code javacArg} with the upper bound of the constraints. If that bound
     *       is a declared or array type, the upper bounds may differ in their primary qualifiers
     *       (see {@link #haveEqualComponents}), and the result has their greatest lower bound: the
     *       type argument of the record is within all of them, independently of the order of the
     *       constraints. Otherwise, as for a type variable {@code U} in {@code ? extends U}, the
     *       upper bounds must be equal. Capture conversion of the result applies the bound of the
     *       type parameter.
     *   <li>If {@code javacArg} is a wildcard with a lower bound, see {@link
     *       #qualifiedLowerBoundedWildcard}.
     * </ul>
     *
     * In any other case, as for a wildcard {@code ? extends CharSequence} and a type parameter with
     * the bound {@code CharSequence & Serializable}, for which javac infers {@code ? extends
     * CharSequence & Serializable}, the result is null, and the caller keeps {@code javacArg} with
     * its defaulted qualifiers.
     *
     * @param atypeFactory the type factory
     * @param javacArg the type argument that is written or that javac inferred
     * @param constraints the type arguments of the matched type that correspond to the type
     *     parameter; not empty
     * @param paramBound the upper bound of the type parameter of the record
     * @return {@code javacArg} with qualifiers from {@code constraints}, or null
     */
    private static @Nullable AnnotatedTypeMirror qualifiedTypeArgument(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror javacArg,
            List<AnnotatedTypeMirror> constraints,
            AnnotatedTypeMirror paramBound) {
        Types types = atypeFactory.types;
        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
        AnnotatedTypeMirror first = constraints.get(0);
        if (javacArg.getKind() != TypeKind.WILDCARD) {
            for (AnnotatedTypeMirror constraint : constraints) {
                if (!constraint.equals(first)) {
                    return null;
                }
            }
            if (!types.isSameType(first.getUnderlyingType(), javacArg.getUnderlyingType())) {
                return null;
            }
            if (types.isSubtype(first.getUnderlyingType(), paramBound.getUnderlyingType())) {
                if (!atypeFactory.getTypeHierarchy().isSubtype(first, paramBound)) {
                    return null;
                }
            } else {
                // The Java bound refers to type parameters of the record, as in {@code T extends
                // Comparable<T>}: compare the primary qualifiers only.
                for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
                    AnnotationMirror anno = first.getEffectiveAnnotationInHierarchy(top);
                    AnnotationMirror boundAnno = paramBound.getEffectiveAnnotationInHierarchy(top);
                    if (anno == null
                            || boundAnno == null
                            || !qualHierarchy.isSubtypeShallow(
                                    anno,
                                    first.getUnderlyingType(),
                                    boundAnno,
                                    paramBound.getUnderlyingType())) {
                        return null;
                    }
                }
            }
            return first.deepCopy();
        }
        AnnotatedTypeMirror javacBound = wildcardUpperBound(javacArg);
        if (javacBound == null) {
            return qualifiedLowerBoundedWildcard(
                    atypeFactory, (AnnotatedWildcardType) javacArg, constraints);
        }
        TypeMirror javacBoundTM = javacBound.getUnderlyingType();
        List<AnnotatedTypeMirror> bounds = new ArrayList<>(constraints.size());
        for (AnnotatedTypeMirror constraint : constraints) {
            boolean isWildcard =
                    constraint.getKind() == TypeKind.WILDCARD
                            || TypesUtils.isCapturedTypeVariable(constraint.getUnderlyingType());
            AnnotatedTypeMirror bound = isWildcard ? wildcardUpperBound(constraint) : constraint;
            if (bound == null) {
                return null;
            }
            if ((javacBound.getKind() == TypeKind.DECLARED
                            || javacBound.getKind() == TypeKind.ARRAY)
                    && !types.isSameType(bound.getUnderlyingType(), javacBoundTM)
                    && TypesUtils.isErasedSubtype(bound.getUnderlyingType(), javacBoundTM, types)) {
                bound = asSuper(atypeFactory, bound, javacBound);
            }
            bound = withJavaTypeOf(atypeFactory, bound, javacBound);
            if (bound == null) {
                return null;
            }
            bounds.add(bound);
        }
        AnnotatedWildcardType result = (AnnotatedWildcardType) javacArg.deepCopy();
        TypeKind boundKind = bounds.get(0).getKind();
        if (boundKind != TypeKind.DECLARED && boundKind != TypeKind.ARRAY) {
            for (AnnotatedTypeMirror bound : bounds) {
                if (!bound.equals(bounds.get(0))) {
                    return null;
                }
            }
            result.setExtendsBound(bounds.get(0).deepCopy());
            return result;
        }
        AnnotationMirrorSet annos = new AnnotationMirrorSet();
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            AnnotationMirror anno = null;
            for (AnnotatedTypeMirror bound : bounds) {
                AnnotationMirror boundAnno = bound.getEffectiveAnnotationInHierarchy(top);
                if (boundAnno == null) {
                    return null;
                }
                anno =
                        anno == null
                                ? boundAnno
                                : qualHierarchy.greatestLowerBoundShallow(
                                        anno, javacBoundTM, boundAnno, javacBoundTM);
            }
            if (anno == null) {
                // Not reached: bounds is not empty.
                return null;
            }
            annos.add(anno);
        }
        AnnotatedTypeMirror resultBound = bounds.get(0).deepCopy();
        resultBound.replaceAnnotations(annos);
        for (int i = 1; i < bounds.size(); i++) {
            if (!haveEqualComponents(resultBound, bounds.get(i))) {
                return null;
            }
        }
        result.setExtendsBound(resultBound);
        return result;
    }

    /**
     * Implements {@link #qualifiedTypeArgument} for a wildcard with a lower bound.
     *
     * <p>The constraints must all be equal. If the constraint is a type, it is the type argument of
     * the record, so its qualifiers hold for both bounds: for {@code @Untainted String} and {@code
     * ? super String}, a value that is read is {@code @Untainted}, and only an {@code @Untainted}
     * value can be written. If the constraint is a wildcard or the capture of one, each bound only
     * says something about the same bound of the result. In particular, the qualifiers of a lower
     * bound do not hold for a value that is read.
     *
     * <p>If the lower bounds are different declared or array types, as for {@code List<@Nullable
     * String>} and {@code ? super ArrayList<String>}, only the primary qualifiers of the lower
     * bound are transferred, and its type arguments or array components keep their defaulted
     * qualifiers.
     *
     * @param atypeFactory the type factory
     * @param javacArg a wildcard with a lower bound, with defaulted qualifiers
     * @param constraints the type arguments of the matched type that correspond to the type
     *     parameter; not empty
     * @return {@code javacArg} with the qualifiers of {@code constraints}, or null if they are not
     *     all equal
     */
    private static @Nullable AnnotatedTypeMirror qualifiedLowerBoundedWildcard(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedWildcardType javacArg,
            List<AnnotatedTypeMirror> constraints) {
        AnnotatedTypeMirror first = constraints.get(0);
        for (AnnotatedTypeMirror constraint : constraints) {
            if (!constraint.equals(first)) {
                return null;
            }
        }
        AnnotatedTypeMirror upper = first;
        AnnotatedTypeMirror lower = first;
        if (first.getKind() == TypeKind.WILDCARD) {
            upper = ((AnnotatedWildcardType) first).getExtendsBound();
            lower = ((AnnotatedWildcardType) first).getSuperBound();
        } else if (TypesUtils.isCapturedTypeVariable(first.getUnderlyingType())) {
            upper = ((AnnotatedTypeVariable) first).getUpperBound();
            lower = ((AnnotatedTypeVariable) first).getLowerBound();
        }

        AnnotatedWildcardType result = javacArg.deepCopy();
        result.getExtendsBound().replaceAnnotations(upper.getEffectiveAnnotations());
        AnnotatedTypeMirror superBound = result.getSuperBound();
        if (atypeFactory.types.isSameType(
                lower.getUnderlyingType(), superBound.getUnderlyingType())) {
            result.setSuperBound(lower.deepCopy());
        } else if (lower.getKind() == TypeKind.DECLARED || lower.getKind() == TypeKind.ARRAY) {
            superBound.replaceAnnotations(lower.getAnnotations());
        } else if (lower.getKind() == TypeKind.NULL
                || !atypeFactory.getTypeHierarchy().isSubtype(superBound, lower)) {
            // For a type variable T and `? super U`, where `U extends T`, the defaulted qualifiers
            // of U are correct unless they are not within T, as for `U extends @Nullable T`.
            superBound.replaceAnnotations(
                    atypeFactory.getQualifierHierarchy().getBottomAnnotations());
        }
        return result;
    }

    /**
     * Returns {@code type} if it has the Java type of {@code javacType}. If both are declared types
     * of the same class, returns a type with the Java type of {@code javacType}, the primary
     * qualifiers of {@code type}, and the qualifiers of those type arguments of {@code type} that
     * {@link #qualifiedTypeArgument} can use. For {@code @Nullable List<@Nullable String>} and
     * {@code List<? extends CharSequence>}, that is {@code @Nullable List<? extends @Nullable
     * CharSequence>}.
     *
     * @param atypeFactory the type factory
     * @param type the type of a matched value, or a part of it
     * @param javacType the corresponding written or inferred type, with defaulted qualifiers
     * @return a type with the Java type of {@code javacType} and qualifiers of {@code type}, or
     *     null
     */
    private static @Nullable AnnotatedTypeMirror withJavaTypeOf(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror type,
            AnnotatedTypeMirror javacType) {
        Types types = atypeFactory.types;
        if (types.isSameType(type.getUnderlyingType(), javacType.getUnderlyingType())) {
            return type;
        }
        if (type.getKind() != TypeKind.DECLARED || javacType.getKind() != TypeKind.DECLARED) {
            return null;
        }
        AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) type;
        AnnotatedDeclaredType result = (AnnotatedDeclaredType) javacType.deepCopy();
        List<AnnotatedTypeMirror> typeArgs = declaredType.getTypeArguments();
        List<AnnotatedTypeMirror> javacArgs = result.getTypeArguments();
        if (!declaredType
                        .getUnderlyingType()
                        .asElement()
                        .equals(result.getUnderlyingType().asElement())
                || typeArgs.size() != javacArgs.size()) {
            return null;
        }
        List<AnnotatedTypeMirror> newArgs = new ArrayList<>(javacArgs.size());
        for (int i = 0; i < javacArgs.size(); i++) {
            AnnotatedTypeMirror javacArg = javacArgs.get(i);
            // The bound of the type parameter is only used for a type argument that is not a
            // wildcard.  Such a type argument is that of `type`, which is within its bound.
            AnnotatedTypeMirror newArg =
                    types.isSameType(
                                    typeArgs.get(i).getUnderlyingType(),
                                    javacArg.getUnderlyingType())
                            ? typeArgs.get(i).deepCopy()
                            : qualifiedTypeArgument(
                                    atypeFactory,
                                    javacArg,
                                    Collections.singletonList(typeArgs.get(i)),
                                    javacArg);
            newArgs.add(newArg == null ? javacArg : newArg);
        }
        result.setTypeArguments(newArgs);
        result.replaceAnnotations(type.getAnnotations());
        return result;
    }

    /**
     * Returns true if {@code type1} and {@code type2}, which have the same Java type and are both
     * declared types or both array types, are equal except perhaps for their primary qualifiers:
     * they have equal enclosing types and equal type arguments, or equal component types.
     *
     * @param type1 a declared or array type
     * @param type2 a type with the same Java type as {@code type1}
     * @return true if the types are equal except perhaps for their primary qualifiers
     */
    private static boolean haveEqualComponents(
            AnnotatedTypeMirror type1, AnnotatedTypeMirror type2) {
        if (type1.getKind() == TypeKind.DECLARED) {
            AnnotatedDeclaredType declared1 = (AnnotatedDeclaredType) type1;
            AnnotatedDeclaredType declared2 = (AnnotatedDeclaredType) type2;
            return Objects.equals(declared1.getEnclosingType(), declared2.getEnclosingType())
                    && declared1.getTypeArguments().equals(declared2.getTypeArguments());
        }
        return ((AnnotatedArrayType) type1)
                .getComponentType()
                .equals(((AnnotatedArrayType) type2).getComponentType());
    }

    /**
     * Returns the upper bound of {@code type} if it is a wildcard without a lower bound or the
     * capture of one, and null otherwise.
     *
     * @param type a type
     * @return the upper bound of {@code type} if it is a wildcard without a lower bound or the
     *     capture of one, and null otherwise
     */
    private static @Nullable AnnotatedTypeMirror wildcardUpperBound(AnnotatedTypeMirror type) {
        if (type.getKind() == TypeKind.WILDCARD) {
            AnnotatedWildcardType wildcard = (AnnotatedWildcardType) type;
            return wildcard.getSuperBound().getKind() == TypeKind.NULL
                    ? wildcard.getExtendsBound()
                    : null;
        }
        if (type.getKind() == TypeKind.TYPEVAR
                && TypesUtils.isCapturedTypeVariable(type.getUnderlyingType())) {
            AnnotatedTypeVariable capture = (AnnotatedTypeVariable) type;
            return capture.getLowerBound().getKind() == TypeKind.NULL
                    ? capture.getUpperBound()
                    : null;
        }
        return null;
    }

    /**
     * Returns the upper bound of {@code type} if it is a wildcard or a captured type variable, and
     * null otherwise. If that bound is itself a wildcard or a captured type variable, returns the
     * bound of that one, and so on. The result is any other type, such as a declared type, an array
     * type, or a type variable that is not captured.
     *
     * <p>The primary annotations of the result differ from the effective annotations of {@code
     * type}, because the declared bound of a type variable is not used. For {@code ? extends V},
     * where {@code V extends @Nullable Object}, the result is {@code V} without a primary
     * annotation, although the effective annotation is {@code @Nullable}. For {@code ?
     * extends @Nullable V}, the result is {@code @Nullable V}.
     *
     * <p>A wildcard or captured type variable that is the component type of an array type is not
     * replaced.
     *
     * @param type a type; not modified
     * @return the upper bound of {@code type}, which is a part of {@code type} and not a copy, or
     *     null if {@code type} is neither a wildcard nor a captured type variable
     */
    public static @Nullable AnnotatedTypeMirror upperBoundOfWildcardOrCapture(
            AnnotatedTypeMirror type) {
        AnnotatedTypeMirror result = null;
        AnnotatedTypeMirror current = type;
        while (true) {
            if (current.getKind() == TypeKind.WILDCARD) {
                current = ((AnnotatedWildcardType) current).getExtendsBound();
            } else if (TypesUtils.isCapturedTypeVariable(current.getUnderlyingType())) {
                current = ((AnnotatedTypeVariable) current).getUpperBound();
            } else {
                return result;
            }
            result = current;
        }
    }

    /**
     * Returns the type of the value that the pattern at {@code patternPath} is matched against: the
     * operand of an {@code instanceof}, the selector of a {@code switch}, or a record component for
     * a pattern nested in a record pattern. Returns null for a pattern elsewhere.
     *
     * @param atypeFactory the type factory
     * @param patternPath the path to a pattern
     * @param operandType the type of the operand or selector that the outermost pattern is matched
     *     against, or null to compute it
     * @return the type of the value that the pattern is matched against, or null
     */
    private static @Nullable AnnotatedTypeMirror matchedType(
            AnnotatedTypeFactory atypeFactory,
            TreePath patternPath,
            @Nullable AnnotatedTypeMirror operandType) {
        TreePath parentPath = patternPath.getParentPath();
        if (parentPath == null) {
            return null;
        }
        Tree parent = parentPath.getLeaf();
        if (parent instanceof InstanceOfTree) {
            return operandType != null
                    ? operandType
                    : atypeFactory.getAnnotatedType(((InstanceOfTree) parent).getExpression());
        }
        if (TreeUtils.isDeconstructionPatternTree(parent)) {
            ExecutableElement accessor = recordComponentAccessor(patternPath);
            return accessor == null
                    ? null
                    : recordComponentType(atypeFactory, patternPath, accessor, operandType);
        }
        if (PatternCaseLabelUtils.isPatternCaseLabelTree(parent)) {
            TreePath casePath = parentPath.getParentPath();
            TreePath switchPath = casePath == null ? null : casePath.getParentPath();
            if (switchPath == null) {
                return null;
            }
            if (operandType != null) {
                return operandType;
            }
            Tree switchTree = switchPath.getLeaf();
            if (switchTree instanceof SwitchTree) {
                return atypeFactory.getAnnotatedType(((SwitchTree) switchTree).getExpression());
            }
            if (TreeUtils.isSwitchExpression(switchTree)) {
                return atypeFactory.getAnnotatedType(
                        SwitchExpressionUtils.getExpression(switchTree));
            }
        }
        return null;
    }

    /**
     * Returns the first component of an intersection type that has the given method.
     *
     * @param intersection an intersection type
     * @param method a method of {@code intersection}
     * @param types the type utilities
     * @return the first component of {@code intersection} that is a subtype of the type that
     *     declares {@code method}
     */
    public static AnnotatedDeclaredType componentWithMethod(
            AnnotatedIntersectionType intersection, ExecutableElement method, Types types) {
        TypeMirror declaringType = types.erasure(method.getEnclosingElement().asType());
        for (AnnotatedTypeMirror component : intersection.getBounds()) {
            if (component.getKind() == TypeKind.DECLARED
                    && types.isSubtype(
                            types.erasure(component.getUnderlyingType()), declaringType)) {
                return (AnnotatedDeclaredType) component;
            }
        }
        throw new BugInCF("No component of %s has the method %s", intersection, method);
    }

    /**
     * Returns all the supertypes (direct or indirect) of the given declared type.
     *
     * @param type a declared type
     * @return all the supertypes of the given type
     */
    public static Set<AnnotatedDeclaredType> getSuperTypes(AnnotatedDeclaredType type) {

        Set<AnnotatedDeclaredType> supertypes = new LinkedHashSet<>();
        if (type == null) {
            return supertypes;
        }

        // Set up a stack containing the type mirror of subtype, which
        // is our starting point.
        Deque<AnnotatedDeclaredType> stack = new ArrayDeque<>();
        stack.push(type);

        while (!stack.isEmpty()) {
            AnnotatedDeclaredType current = stack.pop();

            // For each direct supertype of the current type, if it
            // hasn't already been visited, push it onto the stack and
            // add it to our supertypes set.
            for (AnnotatedDeclaredType supertype : current.directSupertypes()) {
                if (!supertypes.contains(supertype)) {
                    stack.push(supertype);
                    supertypes.add(supertype);
                }
            }
        }

        return Collections.unmodifiableSet(supertypes);
    }

    /**
     * Given a method, return the methods that it overrides.
     *
     * @param method the overriding method
     * @return a map from types to methods that {@code method} overrides
     */
    public static Map<AnnotatedDeclaredType, ExecutableElement> overriddenMethods(
            Elements elements, AnnotatedTypeFactory atypeFactory, ExecutableElement method) {
        TypeElement elem = (TypeElement) method.getEnclosingElement();
        AnnotatedDeclaredType type = atypeFactory.getAnnotatedType(elem);
        Collection<AnnotatedDeclaredType> supertypes = getSuperTypes(type);
        return overriddenMethods(elements, method, supertypes);
    }

    /**
     * Given a method and all supertypes (recursively) of the method's enclosing class, returns the
     * methods that the method overrides.
     *
     * @param method the overriding method
     * @param supertypes the set of supertypes to check for methods that are overridden by {@code
     *     method}
     * @return a map from types to methods that {@code method} overrides
     */
    public static Map<AnnotatedDeclaredType, ExecutableElement> overriddenMethods(
            Elements elements,
            ExecutableElement method,
            Collection<AnnotatedDeclaredType> supertypes) {

        Map<AnnotatedDeclaredType, ExecutableElement> overrides = new LinkedHashMap<>();

        for (AnnotatedDeclaredType supertype : supertypes) {
            TypeElement superElement = (TypeElement) supertype.getUnderlyingType().asElement();
            assert superElement != null;
            // For all methods with the same name in the supertype, add it to the set if
            // the given method overrides it.
            for (ExecutableElement supermethod :
                    ElementFilter.methodsIn(
                            ElementUtils.getEnclosedElementsByName(
                                    superElement, method.getSimpleName()))) {
                if (elements.overrides(method, supermethod, superElement)) {
                    overrides.put(supertype, supermethod);
                    break;
                }
            }
        }

        return Collections.unmodifiableMap(overrides);
    }

    /**
     * A pair of an empty map and false. Used in {@link #findTypeArguments(AnnotatedTypeFactory,
     * ExpressionTree, ExecutableElement, AnnotatedExecutableType, boolean)}.
     */
    private static final TypeArguments emptyFalsePair =
            new TypeArguments(Collections.emptyMap(), false, false, false);

    /**
     * Given a method or constructor invocation, return a mapping of the type variables to their
     * type arguments, if any exist.
     *
     * <p>It uses the method or constructor invocation type arguments if they were specified and
     * otherwise it infers them based on the passed arguments or the return type context, according
     * to JLS 15.12.2.
     *
     * @param atypeFactory the annotated type factory
     * @param expr the method or constructor invocation tree; the passed argument has to be a
     *     subtype of MethodInvocationTree or NewClassTree
     * @param elt the element corresponding to the tree
     * @param preType the (partially annotated) type corresponding to the tree - the result of
     *     AnnotatedTypes.asMemberOf with the receiver and elt
     * @param inferTypeArgs true if the type argument should be inferred
     * @return the mapping of type variables to type arguments for this method or constructor
     *     invocation, and whether unchecked conversion was required to infer the type arguments,
     *     and whether type argument inference needs a defaulted return type
     */
    public static TypeArguments findTypeArguments(
            AnnotatedTypeFactory atypeFactory,
            ExpressionTree expr,
            ExecutableElement elt,
            AnnotatedExecutableType preType,
            boolean inferTypeArgs) {
        if (!(expr instanceof MemberReferenceTree)
                && elt.getTypeParameters().isEmpty()
                && !TreeUtils.isDiamondTree(expr)) {
            return emptyFalsePair;
        }

        List<? extends Tree> targs;
        if (expr instanceof MethodInvocationTree) {
            targs = ((MethodInvocationTree) expr).getTypeArguments();
        } else if (expr instanceof NewClassTree) {
            targs = ((NewClassTree) expr).getTypeArguments();
        } else if (expr instanceof MemberReferenceTree) {
            MemberReferenceTree memRef = ((MemberReferenceTree) expr);
            if (inferTypeArgs && TreeUtils.needsTypeArgInference(memRef)) {
                InferenceResult inferenceResult = atypeFactory.inferTypeArguments(expr, preType);
                return new TypeArguments(
                        inferenceResult.getTypeArgumentsForExpression(expr),
                        inferenceResult.isUncheckedConversion(),
                        inferenceResult.needsDefaultedReturnType(),
                        true);
            }
            targs = memRef.getTypeArguments();
            if (memRef.getTypeArguments() == null) {
                return emptyFalsePair;
            }
        } else {
            // This case should never happen.
            throw new BugInCF("AnnotatedTypes.findTypeArguments: unexpected tree: " + expr);
        }

        // Has the user supplied type arguments?
        if (!targs.isEmpty() && !TreeUtils.isDiamondTree(expr)) {
            List<? extends AnnotatedTypeVariable> tvars = preType.getTypeVariables();
            if (tvars.isEmpty()) {
                // The generic method is erased as a member of a raw type (JLS 4.8).
                return emptyFalsePair;
            }

            Map<TypeVariable, AnnotatedTypeMirror> typeArguments = new HashMap<>();
            for (int i = 0; i < elt.getTypeParameters().size(); ++i) {
                AnnotatedTypeVariable typeVar = tvars.get(i);
                AnnotatedTypeMirror typeArg =
                        atypeFactory.getAnnotatedTypeFromTypeTree(targs.get(i));
                if (!(expr instanceof MemberReferenceTree)
                        && atypeFactory instanceof GenericAnnotatedTypeFactory) {
                    // Standardize the expressions in dependent type annotations, as "map" to
                    // "this.map" in @KeyFor("map"), as for the type of a cast. The type arguments
                    // of a method reference are left as written, like the type of its functional
                    // interface, with which its parameter and return types are compared.
                    ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) atypeFactory)
                            .getDependentTypesHelper()
                            .atExpression(typeArg, expr);
                }
                // TODO: the call to getTypeParameterDeclaration shouldn't be necessary - typeVar
                // already should be a declaration.
                typeArguments.put(typeVar.getUnderlyingType(), typeArg);
            }
            return new TypeArguments(typeArguments, false, false, false);
        } else {
            if (inferTypeArgs) {
                InferenceResult inferenceResult = atypeFactory.inferTypeArguments(expr, preType);
                return new TypeArguments(
                        inferenceResult.getTypeArgumentsForExpression(expr),
                        inferenceResult.isUncheckedConversion(),
                        inferenceResult.needsDefaultedReturnType(),
                        true);
            } else {
                return emptyFalsePair;
            }
        }
    }

    /**
     * Class representing type arguments for a method, constructor, or method reference expression.
     */
    public static class TypeArguments {

        /** A mapping from {@link TypeVariable} to its annotated type argument. */
        public final Map<TypeVariable, AnnotatedTypeMirror> typeArguments;

        /** True if unchecked conversion was needed for inference. */
        public final boolean uncheckedConversion;

        /** Whether type argument inference needs a defaulted return type. */
        public final boolean needsDefaultedReturnType;

        /**
         * Whether {@link #typeArguments} were inferred by the type checker, as opposed to written
         * explicitly by the programmer at the call site.
         */
        public final boolean typeArgumentsInferred;

        /**
         * Creates a {@link TypeArguments} object.
         *
         * @param typeArguments a mapping from {@link TypeVariable} to its annotated type argument
         * @param uncheckedConversion whether unchecked conversion was needed for inference
         * @param needsDefaultedReturnType whether type argument inference needs a defaulted return
         *     type
         * @param typeArgumentsInferred whether {@code typeArguments} were inferred by the type
         *     checker, as opposed to written explicitly by the programmer at the call site
         */
        public TypeArguments(
                Map<TypeVariable, AnnotatedTypeMirror> typeArguments,
                boolean uncheckedConversion,
                boolean needsDefaultedReturnType,
                boolean typeArgumentsInferred) {
            this.typeArguments = typeArguments;
            this.uncheckedConversion = uncheckedConversion;
            this.needsDefaultedReturnType = needsDefaultedReturnType;
            this.typeArgumentsInferred = typeArgumentsInferred;
        }
    }

    /**
     * Returns the lub of two annotated types.
     *
     * @param atypeFactory the type factory
     * @param type1 a type
     * @param type2 another type
     * @return the lub of {@code type1} and {@code type2}
     */
    public static AnnotatedTypeMirror leastUpperBound(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror type1,
            AnnotatedTypeMirror type2) {
        TypeMirror lub =
                TypesUtils.leastUpperBound(
                        type1.getUnderlyingType(),
                        type2.getUnderlyingType(),
                        atypeFactory.getProcessingEnv());
        return leastUpperBound(atypeFactory, type1, type2, lub);
    }

    /**
     * Returns the lub, whose underlying type is {@code lubTypeMirror} of two annotated types.
     *
     * @param atypeFactory a type factory
     * @param type1 annotated type whose underlying type must be a subtype or convertible to
     *     lubTypeMirror
     * @param type2 annotated type whose underlying type must be a subtype or convertible to
     *     lubTypeMirror
     * @param lubTypeMirror underlying type of the returned lub
     * @return the lub of type1 and type2 with underlying type lubTypeMirror
     */
    public static AnnotatedTypeMirror leastUpperBound(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror type1,
            AnnotatedTypeMirror type2,
            TypeMirror lubTypeMirror) {
        return new AtmLubVisitor(atypeFactory).lub(type1, type2, lubTypeMirror);
    }

    /**
     * Returns the least upper bound of the alternatives of a union type. javac treats a union type
     * in a type argument as that type. It is an intersection type if the alternatives have several
     * supertypes in common, such as {@code RuntimeException & Iterable<String>}.
     *
     * <p>If the alternatives have different qualifiers on an invariant type argument, the result is
     * not a supertype of each alternative: for {@code Sink<String>} and {@code Sink<@Nullable
     * String>}, it contains {@code Sink<@Nullable String>}.
     *
     * @param atypeFactory a type factory
     * @param unionType a union type
     * @return the least upper bound of the alternatives of {@code unionType}
     */
    public static AnnotatedTypeMirror leastUpperBound(
            AnnotatedTypeFactory atypeFactory, AnnotatedUnionType unionType) {
        TypeMirror javaLub = ((Type.UnionClassType) unionType.getUnderlyingType()).getLub();
        AnnotatedTypeMirror lub = null;
        for (AnnotatedDeclaredType alternative : unionType.getAlternatives()) {
            // The Java type of the least upper bound of all alternatives is a supertype of each.
            lub =
                    leastUpperBound(
                            atypeFactory, lub == null ? alternative : lub, alternative, javaLub);
        }
        // The type arguments of a raw supertype have no annotations yet.
        atypeFactory.addDefaultAnnotations(lub);
        return lub;
    }

    /**
     * Returns the "annotated greatest lower bound" of {@code type1} and {@code type2}.
     *
     * <p>Suppose that there is an expression e with annotated type T. The underlying type of T must
     * be the same as javac's type for e. (This is a requirement of the Checker Framework.) As a
     * corollary, when computing a glb of atype1 and atype2, it is required that
     * underlyingType(cfGLB(atype1, atype2) == glb(javacGLB(underlyingType(atype1),
     * underlyingType(atype2)). Because of this requirement, the return value of this method (the
     * "annotated GLB") may not be a subtype of one of the types.
     *
     * <p>The "annotated greatest lower bound" is defined as follows:
     *
     * <ol>
     *   <li>If the underlying type of {@code type1} and {@code type2} are the same, then return a
     *       copy of {@code type1} whose primary annotations are the greatest lower bound of the
     *       primary annotations on {@code type1} and {@code type2}.
     *   <li>If the underlying type of {@code type1} is a subtype of the underlying type of {@code
     *       type2}, then return a copy of {@code type1} whose primary annotations are the greatest
     *       lower bound of the primary annotations on {@code type1} and {@code type2}.
     *   <li>If the underlying type of {@code type1} is a supertype of the underlying type of {@code
     *       type2}, then return a copy of {@code type2} whose primary annotations are the greatest
     *       lower bound of the primary annotations on {@code type1} and {@code type2}.
     *   <li>If the underlying type of {@code type1} and {@code type2} are not in a subtyping
     *       relationship, then return an annotated intersection type whose bounds are {@code type1}
     *       and {@code type2}. Its primary annotations are the greatest lower bound of the
     *       effective annotations of {@code type1} and {@code type2}. See {@link
     *       AnnotatedIntersectionType#restrictBounds} for the annotations of the bounds.
     * </ol>
     *
     * @param atypeFactory the AnnotatedTypeFactory
     * @param type1 annotated type
     * @param type2 annotated type
     * @return the annotated glb of type1 and type2
     */
    public static AnnotatedTypeMirror annotatedGLB(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedTypeMirror type1,
            AnnotatedTypeMirror type2) {
        TypeMirror tm1 = type1.getUnderlyingType();
        TypeMirror tm2 = type2.getUnderlyingType();
        TypeMirror glbJava =
                TypesUtils.greatestLowerBound(tm1, tm2, atypeFactory.getProcessingEnv());
        if (glbJava.getKind() == TypeKind.ERROR) {
            if (type1.getKind() == TypeKind.TYPEVAR) {
                return type1;
            }
            if (type2.getKind() == TypeKind.TYPEVAR) {
                return type2;
            }
            // I think the only way error happens is when one of the types is a typevarible, but
            // just in case, just return type1.
            return type1;
        }
        Types types = atypeFactory.types;
        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
        if (types.isSubtype(tm1, tm2)) {
            return glbSubtype(qualHierarchy, type1, type2);
        } else if (types.isSubtype(tm2, tm1)) {
            return glbSubtype(qualHierarchy, type2, type1);
        }

        if (types.isSameType(tm1, glbJava)) {
            return glbSubtype(qualHierarchy, type1, type2);
        } else if (types.isSameType(tm2, glbJava)) {
            return glbSubtype(qualHierarchy, type2, type1);
        }

        if (glbJava.getKind() != TypeKind.INTERSECTION) {
            // If one type isn't a subtype of the other, then GLB must be an intersection.
            throw new BugInCF(
                    "AnnotatedTypes#annotatedGLB: expected intersection, got [%s] %s. "
                            + "type1: %s, type2: %s",
                    glbJava.getKind(), glbJava, type1, type2);
        }
        AnnotationMirrorSet set1 = type1.getEffectiveAnnotations();
        AnnotationMirrorSet set2 = type2.getEffectiveAnnotations();
        Set<? extends AnnotationMirror> glbAnnos =
                qualHierarchy.greatestLowerBoundsShallow(set1, tm1, set2, tm2);

        AnnotatedIntersectionType glb =
                (AnnotatedIntersectionType)
                        AnnotatedTypeMirror.createType(glbJava, atypeFactory, false);

        List<AnnotatedTypeMirror> newBounds = new ArrayList<>(2);
        for (AnnotatedTypeMirror bound : glb.getBounds()) {
            if (types.isSameType(bound.getUnderlyingType(), tm1)) {
                newBounds.add(type1.deepCopy());
            } else if (types.isSameType(bound.getUnderlyingType(), tm2)) {
                newBounds.add(type2.deepCopy());
            } else if (type1.getKind() == TypeKind.INTERSECTION) {
                AnnotatedIntersectionType intertype1 = (AnnotatedIntersectionType) type1;
                for (AnnotatedTypeMirror otherBound : intertype1.getBounds()) {
                    if (types.isSameType(
                            bound.getUnderlyingType(), otherBound.getUnderlyingType())) {
                        newBounds.add(otherBound.deepCopy());
                    }
                }
            } else if (type2.getKind() == TypeKind.INTERSECTION) {
                AnnotatedIntersectionType intertype2 = (AnnotatedIntersectionType) type2;
                for (AnnotatedTypeMirror otherBound : intertype2.getBounds()) {
                    if (types.isSameType(
                            bound.getUnderlyingType(), otherBound.getUnderlyingType())) {
                        newBounds.add(otherBound.deepCopy());
                    }
                }
            } else {
                throw new BugInCF(
                        "Neither %s nor %s is one of the intersection bounds in %s. Bound: %s",
                        type1, type2, bound, glb);
            }
        }

        glb.setBounds(newBounds);
        glb.restrictBounds(glbAnnos);
        return glb;
    }

    /**
     * Returns the annotated greatest lower bound of {@code subtype} and {@code supertype}, where
     * the underlying Java types are in a subtyping relationship.
     *
     * <p>This handles cases 1, 2, and 3 mentioned in the Javadoc of {@link
     * #annotatedGLB(AnnotatedTypeFactory, AnnotatedTypeMirror, AnnotatedTypeMirror)}.
     *
     * @param qualHierarchy the qualifier hierarchy
     * @param subtype annotated type whose underlying type is a subtype of {@code supertype}
     * @param supertype annotated type whose underlying type is a supertype of {@code subtype}
     * @return the annotated greatest lower bound of {@code subtype} and {@code supertype}
     */
    private static AnnotatedTypeMirror glbSubtype(
            QualifierHierarchy qualHierarchy,
            AnnotatedTypeMirror subtype,
            AnnotatedTypeMirror supertype) {
        // glb's own primary annotations are recomputed per hierarchy below, so start from a copy
        // of subtype that has none. For a type variable or wildcard, use shallowCopy(false): a
        // deep copy (they can't be shallow-copied; see their shallowCopy Javadoc) whose primary
        // annotation set alone is cleared. Plain clearAnnotations() would clear the bounds too
        // (recursively, at any nesting depth), but the loop below overwrites a bound only in a
        // hierarchy that needs restricting; every other hierarchy is meant to keep subtype's own
        // bound annotations exactly as they were, which shallowCopy(false) preserves for free.
        AnnotatedTypeMirror glb;
        if (subtype.getKind() == TypeKind.TYPEVAR || subtype.getKind() == TypeKind.WILDCARD) {
            glb = subtype.shallowCopy(false);
        } else if (subtype.getKind() == TypeKind.INTERSECTION) {
            // Clearing the annotations would clear those of the bounds of a type variable among the
            // bounds, too. They are replaced below.
            glb = subtype.deepCopy();
        } else {
            glb = subtype.deepCopy();
            glb.clearAnnotations();
        }

        TypeMirror subTM = subtype.getUnderlyingType();
        TypeMirror superTM = supertype.getUnderlyingType();
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            AnnotationMirror subAnno = subtype.getAnnotationInHierarchy(top);
            AnnotationMirror superAnno = supertype.getAnnotationInHierarchy(top);
            if (subAnno != null && superAnno != null) {
                addGlbAnnotation(
                        glb,
                        qualHierarchy.greatestLowerBoundShallow(
                                subAnno, subTM, superAnno, superTM));
            } else if (subAnno == null && superAnno == null) {
                if (subtype.getKind() != TypeKind.TYPEVAR
                        || supertype.getKind() != TypeKind.TYPEVAR) {
                    throw new BugInCF(
                            "Missing primary annotations: subtype: %s, supertype: %s",
                            subtype, supertype);
                }
            } else if (subAnno == null) {
                if (subtype.getKind() != TypeKind.TYPEVAR) {
                    throw new BugInCF("Missing primary annotations: subtype: %s", subtype);
                }
                AnnotationMirror ubAnno = subtype.getEffectiveAnnotationInHierarchy(top);
                if (ubAnno == null) {
                    ubAnno = top;
                }
                if (!qualHierarchy.isSubtypeQualifiersOnly(ubAnno, superAnno)) {
                    // Instead of superAnno <: ubAnno check for ubAnno <!: superAnno to exclude the
                    // case where ubAnno == superAnno.
                    // We know that `glb` is a type variable, because `subtype` is.
                    // Do not add the annotation to the type variable itself, because that would
                    // change the upper and the lower bound.
                    // Adding the more restrictive `superAnno` only to the upper bound ensures that
                    // the type variable is below `superAnno`.
                    ((AnnotatedTypeVariable) glb).getUpperBound().replaceAnnotation(superAnno);
                }
            } else if (superAnno == null) {
                if (supertype.getKind() != TypeKind.TYPEVAR) {
                    throw new BugInCF("Missing primary annotations: supertype: %s", supertype);
                }
                AnnotationMirror ubAnno = supertype.getEffectiveAnnotationInHierarchy(top);
                if (ubAnno == null) {
                    ubAnno = top;
                }
                addGlbAnnotation(
                        glb,
                        qualHierarchy.greatestLowerBoundShallow(subAnno, subTM, ubAnno, superTM));
            } else {
                throw new BugInCF("GLB: subtype: %s, supertype: %s", subtype, supertype);
            }
        }
        return glb;
    }

    /**
     * Adds {@code anno} to {@code glb}. For an intersection type, restricts the bounds to it, which
     * does not add a primary annotation to a type variable among them.
     *
     * @param glb the greatest lower bound that is being computed; is side-effected by this method
     * @param anno the greatest lower bound of the annotations in one hierarchy
     */
    private static void addGlbAnnotation(AnnotatedTypeMirror glb, AnnotationMirror anno) {
        if (glb.getKind() == TypeKind.INTERSECTION) {
            ((AnnotatedIntersectionType) glb).restrictBounds(Collections.singletonList(anno));
        } else {
            glb.addAnnotation(anno);
        }
    }

    /**
     * Returns the method parameters for the invoked method (or constructor), with the same number
     * of arguments as passed to the invocation tree.
     *
     * <p>This expands the parameters if the call uses varargs or contracts the parameters if the
     * call is to an anonymous class that extends a class with an enclosing type. If the call is
     * neither of these, then the parameters are returned unchanged. For example, String.format is
     * declared to take {@code (String, Object...)}. Given {@code String.format(a, b, c, d)}, this
     * returns (String, Object, Object, Object).
     *
     * @param atypeFactory the type factory to use for fetching annotated types
     * @param method the method or constructor's type
     * @param args the arguments to the method or constructor invocation
     * @param invok the method or constructor invocation
     * @return a list of the types that the invocation arguments need to be subtype of; has the same
     *     length as {@code args}
     */
    public static List<AnnotatedTypeMirror> adaptParameters(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedExecutableType method,
            List<? extends ExpressionTree> args,
            Tree invok) {
        List<AnnotatedTypeMirror> parameters = method.getParameterTypes();
        // Handle anonymous constructors that extend a class with an enclosing type: the first
        // parameter is the enclosing instance, which is not among the arguments.
        if (invok instanceof NewClassTree
                && TreeUtils.hasEnclosingInstanceParameter(
                        method.getElement(), (NewClassTree) invok)) {
            parameters = parameters.subList(1, parameters.size());
        }

        // Handle vararg methods.
        if (!TreeUtils.isVarargsCall(invok)) {
            return parameters;
        }
        if (parameters.isEmpty()) {
            throw new BugInCF("isVarargsCall but parameters is empty: %s", invok);
        }

        AnnotatedTypeMirror lastParam = parameters.get(parameters.size() - 1);
        if (!(lastParam instanceof AnnotatedArrayType)) {
            throw new BugInCF(
                    String.format(
                            "for varargs call %s, last parameter %s is not an array",
                            invok, lastParam));
        }
        AnnotatedArrayType varargs = (AnnotatedArrayType) lastParam;

        if (parameters.size() == args.size()) {
            // Check if one sent an element or an array
            AnnotatedTypeMirror lastArg = atypeFactory.getAnnotatedType(args.get(args.size() - 1));
            if (lastArg.getKind() == TypeKind.NULL
                    || (lastArg.getKind() == TypeKind.ARRAY
                            && getArrayDepth(varargs)
                                    == getArrayDepth((AnnotatedArrayType) lastArg))) {
                return parameters;
            }
        }

        // Pre-size to the final element count (args.size()) to avoid ArrayList growth while
        // appending the expanded varargs components.
        List<AnnotatedTypeMirror> expanded = new ArrayList<>(args.size());
        expanded.addAll(parameters.subList(0, parameters.size() - 1));
        for (int i = args.size() - expanded.size(); i > 0; --i) {
            expanded.add(varargs.getComponentType().deepCopy());
        }

        return expanded;
    }

    /**
     * Returns the method parameters for the invoked method, with the same number of formal
     * parameters as the arguments in the given list.
     *
     * @param method the method's type
     * @param args the types of the arguments at the call site
     * @return the method parameters, with varargs replaced by instances of its component type
     */
    public static List<AnnotatedTypeMirror> expandVarargsParametersFromTypes(
            AnnotatedExecutableType method, List<AnnotatedTypeMirror> args) {
        List<AnnotatedTypeMirror> parameters = method.getParameterTypes();
        if (!method.getElement().isVarArgs()) {
            return parameters;
        }

        AnnotatedArrayType varargs = (AnnotatedArrayType) parameters.get(parameters.size() - 1);

        if (parameters.size() == args.size()) {
            // Check if the client passed an element or an array.
            AnnotatedTypeMirror lastArg = args.get(args.size() - 1);
            if (lastArg.getKind() == TypeKind.ARRAY
                    && (getArrayDepth(varargs) == getArrayDepth((AnnotatedArrayType) lastArg)
                            // If the array depths don't match, but the component type of the vararg
                            // is a type variable, then that type variable might later be
                            // substituted for an array.
                            || varargs.getComponentType().getKind() == TypeKind.TYPEVAR)) {
                return parameters;
            }
        }

        // Pre-size to the final element count (args.size()) to avoid ArrayList growth while
        // appending the expanded varargs components.
        List<AnnotatedTypeMirror> expanded = new ArrayList<>(args.size());
        expanded.addAll(parameters.subList(0, parameters.size() - 1));
        for (int i = args.size() - expanded.size(); i > 0; --i) {
            expanded.add(varargs.getComponentType());
        }

        return expanded;
    }

    /**
     * Returns the parameter types of {@code overridden} that correspond to parameters of the
     * overriding method: for an unbound method reference, all but the first, which is the receiver
     * of the referenced method.
     *
     * @param overriderTree the declaration of the overriding method, or a method reference
     * @param overridden the type of the overridden method
     * @return the parameter types of {@code overridden} that correspond to parameters of the
     *     overriding method
     */
    public static List<AnnotatedTypeMirror> overriddenParameters(
            Tree overriderTree, AnnotatedExecutableType overridden) {
        List<AnnotatedTypeMirror> overriddenParams = overridden.getParameterTypes();
        // See https://docs.oracle.com/javase/specs/jls/se17/html/jls-15.html#jls-15.13.1
        // The functional interface of an unbound member reference has an extra parameter (the
        // receiver).
        if (overriderTree instanceof MemberReferenceTree
                && MemberReferenceKind.getMemberReferenceKind((MemberReferenceTree) overriderTree)
                        == MemberReferenceKind.UNBOUND) {
            overriddenParams = new ArrayList<>(overriddenParams);
            overriddenParams.remove(0);
        }
        return overriddenParams;
    }

    /**
     * Returns the parameter types of the overriding method that correspond to {@code
     * overriddenParams}: for a method reference to a varargs method, its variable arity parameter
     * is expanded to the number of parameters of the functional interface.
     *
     * @param overriderTree the declaration of the overriding method, or a method reference
     * @param overrider the type of the overriding method
     * @param overriddenParams the result of {@link #overriddenParameters} for {@code overridden}
     * @param overridden the type of the overridden method
     * @return the parameter types of {@code overrider}, one for each of {@code overriddenParams}
     */
    public static List<AnnotatedTypeMirror> overriderParameters(
            Tree overriderTree,
            AnnotatedExecutableType overrider,
            List<AnnotatedTypeMirror> overriddenParams,
            AnnotatedExecutableType overridden) {
        if (overriderTree instanceof MemberReferenceTree
                && overrider.isVarargs()
                && !overridden.isVarargs()) {
            return expandVarargsParametersFromTypes(overrider, overriddenParams);
        }
        return overrider.getParameterTypes();
    }

    /**
     * Given an AnnotatedExecutableType of a method or constructor declaration, get the parameter
     * type expected at the indexth position (unwrapping varargs if necessary).
     *
     * @param methodType the type of a method or constructor containing the parameter to return
     * @param index position of the parameter type to return
     * @return the type of the parameter in the index position. If that parameter is a varArgs,
     *     return the component type of the varargs and NOT the array type.
     */
    public static AnnotatedTypeMirror getAnnotatedTypeMirrorOfParameter(
            AnnotatedExecutableType methodType, int index) {
        List<AnnotatedTypeMirror> parameterTypes = methodType.getParameterTypes();
        boolean hasVarargs = methodType.getElement().isVarArgs();

        int lastIndex = parameterTypes.size() - 1;
        AnnotatedTypeMirror lastType = parameterTypes.get(lastIndex);
        boolean parameterBeforeVarargs = index < lastIndex;
        if (!parameterBeforeVarargs && lastType instanceof AnnotatedArrayType) {
            AnnotatedArrayType arrayType = (AnnotatedArrayType) lastType;
            if (hasVarargs) {
                return arrayType.getComponentType();
            }
        }
        return parameterTypes.get(index);
    }

    /**
     * Returns the depth of the array type of the provided array.
     *
     * @param array the type of the array
     * @return the depth of the provided array
     */
    public static int getArrayDepth(AnnotatedArrayType array) {
        int counter = 0;
        AnnotatedTypeMirror type = array;
        while (type.getKind() == TypeKind.ARRAY) {
            counter++;
            type = ((AnnotatedArrayType) type).getComponentType();
        }
        return counter;
    }

    // The innermost *array* type.
    public static AnnotatedTypeMirror innerMostType(AnnotatedTypeMirror t) {
        AnnotatedTypeMirror inner = t;
        while (inner.getKind() == TypeKind.ARRAY) {
            inner = ((AnnotatedArrayType) inner).getComponentType();
        }
        return inner;
    }

    /**
     * Checks whether type contains the given modifier, also recursively in type arguments and
     * arrays. This method might be easier to implement directly as instance method in
     * AnnotatedTypeMirror; it corresponds to a "deep" version of {@link
     * AnnotatedTypeMirror#hasAnnotation(AnnotationMirror)}.
     *
     * @param type the type to search
     * @param modifier the modifier to search for
     * @return true if the type contains the modifier
     */
    public static boolean containsModifier(AnnotatedTypeMirror type, AnnotationMirror modifier) {
        return containsModifierImpl(
                type, modifier, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    /**
     * For type variables we might hit the same type again. We keep a set of visited types.
     * Identity-based: the recursion visits actual ATM nodes, so identity is the relation that
     * matches the recursion structure.
     *
     * @param type the type to search
     * @param modifier the modifier to search for
     * @param visited the identity-based set of visited types
     * @return whether the type contains the modifier
     */
    private static boolean containsModifierImpl(
            AnnotatedTypeMirror type, AnnotationMirror modifier, Set<AnnotatedTypeMirror> visited) {
        if (type.hasAnnotation(modifier)) {
            return true;
        }
        if (!visited.add(type)) {
            return false;
        }

        boolean found = false;
        if (type.getKind() == TypeKind.DECLARED) {
            AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) type;
            for (AnnotatedTypeMirror typeMirror : declaredType.getTypeArguments()) {
                found |= containsModifierImpl(typeMirror, modifier, visited);
                if (found) {
                    break;
                }
            }
        } else if (type.getKind() == TypeKind.ARRAY) {
            AnnotatedArrayType arrayType = (AnnotatedArrayType) type;
            found = containsModifierImpl(arrayType.getComponentType(), modifier, visited);
        } else if (type.getKind() == TypeKind.TYPEVAR) {
            AnnotatedTypeVariable atv = (AnnotatedTypeVariable) type;
            if (atv.getUpperBound() != null) {
                found = containsModifierImpl(atv.getUpperBound(), modifier, visited);
            }
            if (!found && atv.getLowerBound() != null) {
                found = containsModifierImpl(atv.getLowerBound(), modifier, visited);
            }
        } else if (type.getKind() == TypeKind.WILDCARD) {
            AnnotatedWildcardType awc = (AnnotatedWildcardType) type;
            if (awc.getExtendsBound() != null) {
                found = containsModifierImpl(awc.getExtendsBound(), modifier, visited);
            }
            if (!found && awc.getSuperBound() != null) {
                found = containsModifierImpl(awc.getSuperBound(), modifier, visited);
            }
        }

        return found;
    }

    /** java.lang.annotation.Annotation.class canonical name. */
    private static final @CanonicalName String annotationClassName =
            java.lang.annotation.Annotation.class.getCanonicalName();

    /**
     * Returns true if the underlying type of this atm is a java.lang.annotation.Annotation.
     *
     * @param atm the type to check
     * @return true if the underlying type of this atm is a java.lang.annotation.Annotation
     * @deprecated This method is unused and will be removed.
     */
    @Deprecated // 2026-11-12
    public static boolean isJavaLangAnnotation(AnnotatedTypeMirror atm) {
        return TypesUtils.isDeclaredOfName(atm.getUnderlyingType(), annotationClassName);
    }

    /**
     * Returns true if atm is an Annotation interface, i.e., an implementation of
     * java.lang.annotation.Annotation. Given {@code @interface MyAnno}, a call to {@code
     * implementsAnnotation} returns true when called on an AnnotatedDeclaredType representing a use
     * of MyAnno.
     *
     * @param atm the type to check
     * @return true if atm is an Annotation interface
     * @deprecated This method is unused and will be removed.
     */
    @Deprecated // 2026-11-12
    public static boolean implementsAnnotation(AnnotatedTypeMirror atm) {
        if (atm.getKind() != TypeKind.DECLARED) {
            return false;
        }
        AnnotatedTypeMirror.AnnotatedDeclaredType declaredType =
                (AnnotatedTypeMirror.AnnotatedDeclaredType) atm;

        Symbol.ClassSymbol classSymbol =
                (Symbol.ClassSymbol) declaredType.getUnderlyingType().asElement();
        for (Type iface : classSymbol.getInterfaces()) {
            if (TypesUtils.isDeclaredOfName(iface, annotationClassName)) {
                return true;
            }
        }

        return false;
    }

    public static boolean isEnum(AnnotatedTypeMirror typeMirror) {
        if (typeMirror.getKind() == TypeKind.DECLARED) {
            AnnotatedDeclaredType adt = (AnnotatedDeclaredType) typeMirror;
            return TypesUtils.isDeclaredOfName(
                    adt.getUnderlyingType(), java.lang.Enum.class.getName());
        }

        return false;
    }

    public static boolean isDeclarationOfJavaLangEnum(
            Types types, Elements elements, AnnotatedTypeMirror typeMirror) {
        if (isEnum(typeMirror)) {
            return elements.getTypeElement(Enum.class.getCanonicalName())
                    .equals(((AnnotatedDeclaredType) typeMirror).getUnderlyingType().asElement());
        }

        return false;
    }

    /**
     * Returns true if the typeVar1 and typeVar2 are two uses of the same type variable.
     *
     * @param types type utils
     * @param typeVar1 a type variable
     * @param typeVar2 a type variable
     * @return true if the typeVar1 and typeVar2 are two uses of the same type variable
     */
    // This is an equals method but @EqualsMethod can't be used
    // because this method has 3 arguments.
    @SuppressWarnings({"interning:not.interned", "TypeEquals"})
    public static boolean haveSameDeclaration(
            Types types, AnnotatedTypeVariable typeVar1, AnnotatedTypeVariable typeVar2) {

        if (typeVar1.getUnderlyingType() == typeVar2.getUnderlyingType()) {
            return true;
        }
        return types.isSameType(typeVar1.getUnderlyingType(), typeVar2.getUnderlyingType());
    }

    /**
     * When overriding a method, you must include the same number of type parameters as the base
     * method. By index, these parameters are considered equivalent to the type parameters of the
     * overridden method.
     *
     * <p>Necessary conditions:
     *
     * <ul>
     *   <li>Both type variables are defined in methods.
     *   <li>One of the two methods overrides the other.
     *   <li>Within their method declaration, both types have the same type parameter index.
     * </ul>
     *
     * @return true if type1 and type2 are corresponding type variables (that is, either one
     *     "overrides" the other)
     */
    public static boolean areCorrespondingTypeVariables(
            Elements elements, AnnotatedTypeVariable type1, AnnotatedTypeVariable type2) {
        TypeParameterElement type1ParamElem =
                (TypeParameterElement) type1.getUnderlyingType().asElement();
        TypeParameterElement type2ParamElem =
                (TypeParameterElement) type2.getUnderlyingType().asElement();

        if (type1ParamElem.getGenericElement() instanceof ExecutableElement
                && type2ParamElem.getGenericElement() instanceof ExecutableElement) {
            ExecutableElement type1Executable =
                    (ExecutableElement) type1ParamElem.getGenericElement();
            ExecutableElement type2Executable =
                    (ExecutableElement) type2ParamElem.getGenericElement();

            TypeElement type1Class = (TypeElement) type1Executable.getEnclosingElement();
            TypeElement type2Class = (TypeElement) type2Executable.getEnclosingElement();

            boolean methodIsOverridden =
                    elements.overrides(type1Executable, type2Executable, type1Class)
                            || elements.overrides(type2Executable, type1Executable, type2Class);
            if (methodIsOverridden) {
                boolean haveSameIndex =
                        type1Executable.getTypeParameters().indexOf(type1ParamElem)
                                == type2Executable.getTypeParameters().indexOf(type2ParamElem);
                return haveSameIndex;
            }
        }

        return false;
    }

    /**
     * When comparing types against the bounds of a type variable, we may encounter other type
     * variables, wildcards, and intersections in those bounds. This method traverses the bounds
     * until it finds a concrete type from which it can pull an annotation.
     *
     * @param top the top of the hierarchy for which you are searching
     * @return the AnnotationMirror that represents the type of toSearch in the hierarchy of top
     */
    public static AnnotationMirror findEffectiveAnnotationInHierarchy(
            QualifierHierarchy qualHierarchy, AnnotatedTypeMirror toSearch, AnnotationMirror top) {
        return findEffectiveAnnotationInHierarchy(qualHierarchy, toSearch, top, false);
    }

    /**
     * When comparing types against the bounds of a type variable, we may encounter other type
     * variables, wildcards, and intersections in those bounds. This method traverses the bounds
     * until it finds a concrete type from which it can pull an annotation.
     *
     * @param top the top of the hierarchy for which you are searching
     * @param canBeEmpty true if the effective type can have NO annotation in the hierarchy
     *     specified by top. If this param is false, an exception will be thrown if no annotation is
     *     found. Otherwise the result is null.
     * @return the AnnotationMirror that represents the type of {@code toSearch} in the hierarchy of
     *     {@code top}
     */
    public static @Nullable AnnotationMirror findEffectiveAnnotationInHierarchy(
            QualifierHierarchy qualHierarchy,
            AnnotatedTypeMirror toSearch,
            AnnotationMirror top,
            boolean canBeEmpty) {
        AnnotatedTypeMirror source = toSearch;
        while (source.getAnnotationInHierarchy(top) == null) {

            switch (source.getKind()) {
                case TYPEVAR:
                    source = ((AnnotatedTypeVariable) source).getUpperBound();
                    break;

                case WILDCARD:
                    source = ((AnnotatedWildcardType) source).getExtendsBound();
                    break;

                case INTERSECTION:
                    // if there are multiple conflicting annotations, choose the lowest
                    AnnotationMirror glb =
                            glbOfBoundsInHierarchy(
                                    (AnnotatedIntersectionType) source, top, qualHierarchy);

                    if (glb == null) {
                        throw new BugInCF(
                                "AnnotatedIntersectionType has no annotation in hierarchy "
                                        + "on any of its supertypes."
                                        + System.lineSeparator()
                                        + "intersectionType="
                                        + source);
                    }
                    return glb;

                default:
                    if (canBeEmpty) {
                        return null;
                    }

                    throw new BugInCF(
                            StringsPlume.joinLines(
                                    "Unexpected AnnotatedTypeMirror with no primary annotation.",
                                    "toSearch=" + toSearch,
                                    "top=" + top,
                                    "source=" + source));
            }
        }

        return source.getAnnotationInHierarchy(top);
    }

    /**
     * This method returns the effective annotation on the lower bound of a type, or on the type
     * itself if the type has no lower bound (it is not a type variable, wildcard, or intersection).
     *
     * @param qualHierarchy the qualifier hierarchy
     * @param toSearch the type whose lower bound to examine
     * @return the set of effective annotation mirrors in all hierarchies
     */
    public static AnnotationMirrorSet findEffectiveLowerBoundAnnotations(
            QualifierHierarchy qualHierarchy, AnnotatedTypeMirror toSearch) {
        AnnotatedTypeMirror source = toSearch;
        TypeKind kind = source.getKind();
        while (kind == TypeKind.TYPEVAR
                || kind == TypeKind.WILDCARD
                || kind == TypeKind.INTERSECTION) {

            switch (source.getKind()) {
                case TYPEVAR:
                    source = ((AnnotatedTypeVariable) source).getLowerBound();
                    break;

                case WILDCARD:
                    source = ((AnnotatedWildcardType) source).getSuperBound();
                    break;

                case INTERSECTION:
                    // if there are multiple conflicting annotations, choose the lowest
                    AnnotationMirrorSet glb =
                            glbOfBounds((AnnotatedIntersectionType) source, qualHierarchy);
                    return glb;

                default:
                    throw new BugInCF(
                            "Unexpected AnnotatedTypeMirror with no primary annotation;"
                                    + " toSearch="
                                    + toSearch
                                    + " source="
                                    + source);
            }

            kind = source.getKind();
        }

        return source.getAnnotations();
    }

    /**
     * When comparing types against the bounds of a type variable, we may encounter other type
     * variables, wildcards, and intersections in those bounds. This method traverses the bounds
     * until it finds a concrete type from which it can pull an annotation. This occurs for every
     * hierarchy in QualifierHierarchy.
     *
     * @param qualHierarchy the qualifier hierarchy
     * @param toSearch the type whose effective annotations to determine
     * @return the set of effective annotation mirrors in all hierarchies
     */
    public static AnnotationMirrorSet findEffectiveAnnotations(
            QualifierHierarchy qualHierarchy, AnnotatedTypeMirror toSearch) {
        AnnotatedTypeMirror source = toSearch;
        TypeKind kind = source.getKind();
        while (kind == TypeKind.TYPEVAR
                || kind == TypeKind.WILDCARD
                || kind == TypeKind.INTERSECTION) {

            switch (source.getKind()) {
                case TYPEVAR:
                    source = ((AnnotatedTypeVariable) source).getUpperBound();
                    break;

                case WILDCARD:
                    source = ((AnnotatedWildcardType) source).getExtendsBound();
                    break;

                case INTERSECTION:
                    // if there are multiple conflicting annotations, choose the lowest
                    AnnotationMirrorSet glb =
                            glbOfBounds((AnnotatedIntersectionType) source, qualHierarchy);
                    return glb;

                default:
                    throw new BugInCF(
                            "Unexpected AnnotatedTypeMirror with no primary annotation;"
                                    + " toSearch="
                                    + toSearch
                                    + " source="
                                    + source);
            }

            kind = source.getKind();
        }

        return source.getAnnotations();
    }

    private static AnnotationMirror glbOfBoundsInHierarchy(
            AnnotatedIntersectionType isect,
            AnnotationMirror top,
            QualifierHierarchy qualHierarchy) {
        AnnotationMirror anno = isect.getAnnotationInHierarchy(top);
        for (AnnotatedTypeMirror bound : isect.getBounds()) {
            AnnotationMirror boundAnno = bound.getAnnotationInHierarchy(top);
            if (boundAnno != null
                    && (anno == null
                            || qualHierarchy.isSubtypeShallow(
                                    boundAnno,
                                    bound.getUnderlyingType(),
                                    anno,
                                    isect.getUnderlyingType()))) {
                anno = boundAnno;
            }
        }

        return anno;
    }

    /**
     * Gets the lowest primary annotation of all bounds in the intersection.
     *
     * @param isect the intersection for which we are glbing bounds
     * @param qualHierarchy the qualifier used to get the hierarchies in which to glb
     * @return a set of annotations representing the glb of the intersection's bounds
     */
    public static AnnotationMirrorSet glbOfBounds(
            AnnotatedIntersectionType isect, QualifierHierarchy qualHierarchy) {
        AnnotationMirrorSet result = new AnnotationMirrorSet();
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            AnnotationMirror glbAnno = glbOfBoundsInHierarchy(isect, top, qualHierarchy);
            if (glbAnno != null) {
                result.add(glbAnno);
            }
        }

        return result;
    }

    // For Wildcards, isSuperBound() and isExtendsBound() will return true if isUnbound() does.
    // But don't use isUnbound(), because as of Java 18, it returns true for "? extends Object".

    /**
     * This method identifies wildcard types that are unbound.
     *
     * @param wildcardType the type to check
     * @return true if the given card is an unbounded wildcard
     */
    public static boolean hasNoExplicitBound(AnnotatedTypeMirror wildcardType) {
        return TypesUtils.hasNoExplicitBound(wildcardType.getUnderlyingType());
    }

    /**
     * Returns true if wildcard type has an explicit super bound.
     *
     * @param wildcardType the wildcard type to test
     * @return true if wildcard type is explicitly super bounded
     */
    public static boolean hasExplicitSuperBound(AnnotatedTypeMirror wildcardType) {
        return TypesUtils.hasExplicitSuperBound(wildcardType.getUnderlyingType());
    }

    /**
     * Returns true if wildcard type has an explicit extends bound.
     *
     * @param wildcardType the wildcard type to test
     * @return true if wildcard type is explicitly extends bounded
     */
    public static boolean hasExplicitExtendsBound(AnnotatedTypeMirror wildcardType) {
        return TypesUtils.hasExplicitExtendsBound(wildcardType.getUnderlyingType());
    }

    /**
     * Returns true if this type is super bounded or unbounded.
     *
     * @param wildcardType the wildcard type to test
     * @return true if this type is super bounded or unbounded
     */
    public static boolean isUnboundedOrSuperBounded(AnnotatedWildcardType wildcardType) {
        return TypesUtils.isUnboundedOrSuperBounded(wildcardType.getUnderlyingType());
    }

    /**
     * Returns true if this type is extends bounded or unbounded.
     *
     * @param wildcardType the wildcard type to test
     * @return true if this type is extends bounded or unbounded
     */
    public static boolean isUnboundedOrExtendsBounded(AnnotatedWildcardType wildcardType) {
        return TypesUtils.isUnboundedOrExtendsBounded(wildcardType.getUnderlyingType());
    }

    /**
     * Copies explicit annotations and annotations resulting from resolution of polymorphic
     * qualifiers from {@code constructor} to {@code returnType}. If {@code returnType} has an
     * annotation in the same hierarchy of an annotation to be copied, that annotation is not
     * copied. An annotation written on the constructor as an alias is recognized as explicit the
     * same way its canonical form would be, though what is actually copied is the (already
     * canonicalized) annotation from {@code constructorType}'s own return type, not the alias
     * itself.
     *
     * @param atypeFactory type factory
     * @param returnType return type to copy annotations to
     * @param constructorType the ATM for the constructor
     * @deprecated the framework no longer uses this method: {@link
     *     AnnotatedTypeFactory#getResultingTypeOfConstructorMemberReference} gives a constructor
     *     reference all qualifiers of the constructor's result, as {@code new} does
     */
    @Deprecated // 2026-11-08
    public static void copyOnlyExplicitConstructorAnnotations(
            AnnotatedTypeFactory atypeFactory,
            AnnotatedDeclaredType returnType,
            AnnotatedExecutableType constructorType) {

        // TODO: There will be a nicer way to access this in 308 soon.
        List<Attribute.TypeCompound> decall =
                ((Symbol) constructorType.getElement()).getRawTypeAttributes();
        AnnotationMirrorSet decret = new AnnotationMirrorSet();
        for (Attribute.TypeCompound da : decall) {
            if (da.position.type == com.sun.tools.javac.code.TargetType.METHOD_RETURN) {
                decret.add(da);
            }
        }

        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();

        // Collect all polymorphic qualifiers; we should substitute them.
        AnnotationMirrorSet polys = new AnnotationMirrorSet();
        for (AnnotationMirror anno : returnType.getAnnotations()) {
            if (qualHierarchy.isPolymorphicQualifier(anno)) {
                polys.add(anno);
            }
        }

        for (AnnotationMirror cta : constructorType.getReturnType().getAnnotations()) {
            AnnotationMirror ctatop = qualHierarchy.getTopAnnotation(cta);
            if (returnType.hasAnnotationInHierarchy(cta)) {
                continue;
            }
            if (atypeFactory.isSupportedQualifier(cta)) {
                for (AnnotationMirror fromDecl : decret) {
                    // fromDecl comes from getRawTypeAttributes(), not from addAnnotation, so it
                    // is as written and may be an alias; getTopAnnotation requires an already
                    // supported qualifier, so resolve fromDecl before calling it.
                    AnnotationMirror supportedFromDecl =
                            atypeFactory.asSupportedQualifier(fromDecl);
                    if (supportedFromDecl != null
                            && AnnotationUtils.areSame(
                                    ctatop, qualHierarchy.getTopAnnotation(supportedFromDecl))) {
                        returnType.addAnnotation(cta);
                        break;
                    }
                }
            }

            // Go through the polymorphic qualifiers and see whether
            // there is anything left to replace.
            for (AnnotationMirror pa : polys) {
                if (AnnotationUtils.areSame(ctatop, qualHierarchy.getTopAnnotation(pa))) {
                    returnType.replaceAnnotation(cta);
                    break;
                }
            }
        }
    }

    /**
     * Add all the annotations in {@code declaredType} to {@code annotatedDeclaredType}.
     *
     * <p>(The {@code TypeMirror} returned by {@code annotatedDeclaredType#getUnderlyingType} may
     * not have all the annotations on the type, so allow the user to specify a different one.)
     *
     * @param annotatedDeclaredType annotated type to which annotations are added
     * @param declaredType a type that may have annotations
     */
    public static void applyAnnotationsFromDeclaredType(
            AnnotatedDeclaredType annotatedDeclaredType, DeclaredType declaredType) {
        TypeMirror underlyingTypeMirror = declaredType;
        while (annotatedDeclaredType != null) {
            List<? extends AnnotationMirror> annosOnTypeMirror =
                    underlyingTypeMirror.getAnnotationMirrors();
            annotatedDeclaredType.addAnnotations(annosOnTypeMirror);
            annotatedDeclaredType = annotatedDeclaredType.getEnclosingType();
            underlyingTypeMirror = ((DeclaredType) underlyingTypeMirror).getEnclosingType();
        }
    }

    /**
     * Returns true if {@code type} is a type argument to a type whose {@code #underlyingType} is
     * raw. The Checker Framework gives raw types wildcard type arguments so that the annotated type
     * can be used as if the annotated type was not raw.
     *
     * @param type an annotated type
     * @return true if this is a type argument to a type whose {@code #underlyingType} is raw
     */
    public static boolean isTypeArgOfRawType(AnnotatedTypeMirror type) {
        return type.getKind() == TypeKind.WILDCARD
                && ((AnnotatedWildcardType) type).isTypeArgOfRawType();
    }
}
