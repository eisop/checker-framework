package org.checkerframework.javacutil;

import com.sun.source.tree.ClassTree;
import com.sun.tools.javac.code.BoundKind;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symtab;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.Type.CapturedType;
import com.sun.tools.javac.code.Type.ClassType;
import com.sun.tools.javac.code.TypeTag;
import com.sun.tools.javac.model.JavacTypes;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;
import com.sun.tools.javac.util.Context;
import com.sun.tools.javac.util.Names;

import org.checkerframework.checker.interning.qual.EqualsMethod;
import org.checkerframework.checker.interning.qual.Interned;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.BinaryName;
import org.checkerframework.checker.signature.qual.CanonicalNameOrEmpty;
import org.checkerframework.checker.signature.qual.DotSeparatedIdentifiers;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.ImmutableTypes;
import org.plumelib.util.StringsPlume;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Name;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.PrimitiveType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.UnionType;
import javax.lang.model.type.WildcardType;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/**
 * A utility class that helps with {@link TypeMirror}s. It complements {@link Types}, providing
 * methods that {@link Types} does not.
 */
public final class TypesUtils {

    /** Class cannot be instantiated. */
    private TypesUtils() {
        throw new AssertionError("Class TypesUtils cannot be instantiated.");
    }

    // Creating types

    /**
     * Returns the {@link TypeMirror} for a given {@link Class}.
     *
     * @param clazz a class
     * @param types the type utilities
     * @param elements the element utilities
     * @return the TypeMirror for {@code clazz}
     */
    public static TypeMirror typeFromClass(Class<?> clazz, Types types, Elements elements) {
        if (clazz == void.class) {
            return types.getNoType(TypeKind.VOID);
        } else if (clazz.isPrimitive()) {
            String primitiveName = clazz.getName().toUpperCase(Locale.ROOT);
            TypeKind primitiveKind = TypeKind.valueOf(primitiveName);
            return types.getPrimitiveType(primitiveKind);
        } else if (clazz.isArray()) {
            TypeMirror componentType = typeFromClass(clazz.getComponentType(), types, elements);
            return types.getArrayType(componentType);
        } else {
            String name = clazz.getCanonicalName();
            assert name != null : "@AssumeAssertion(nullness): assumption";
            TypeElement element = elements.getTypeElement(name);
            if (element == null) {
                throw new BugInCF("No element for: " + clazz);
            }
            return element.asType();
        }
    }

    /**
     * Returns an {@link ArrayType} with elements of type {@code componentType}.
     *
     * @param componentType the component type of the created array type
     * @param types the type utilities
     * @return an {@link ArrayType} whose elements have type {@code componentType}
     */
    public static ArrayType createArrayType(TypeMirror componentType, Types types) {
        JavacTypes t = (JavacTypes) types;
        return t.getArrayType(componentType);
    }

    // Creating a Class<?>

    /**
     * Returns the {@link Class} for a given {@link TypeMirror}. Returns {@code Object.class} if it
     * cannot determine anything more specific.
     *
     * @param typeMirror a TypeMirror
     * @return the class for {@code typeMirror}
     */
    public static Class<?> getClassFromType(TypeMirror typeMirror) {
        switch (typeMirror.getKind()) {
            case INT:
                return int.class;
            case LONG:
                return long.class;
            case SHORT:
                return short.class;
            case BYTE:
                return byte.class;
            case CHAR:
                return char.class;
            case DOUBLE:
                return double.class;
            case FLOAT:
                return float.class;
            case BOOLEAN:
                return boolean.class;

            case ARRAY:
                Class<?> componentClass =
                        getClassFromType(((ArrayType) typeMirror).getComponentType());
                // In Java 12, use this instead:
                // return fooClass.arrayType();
                return java.lang.reflect.Array.newInstance(componentClass, 0).getClass();

            case DECLARED:
                // BUG: need to compute a @ClassGetName, but this code computes a
                // @CanonicalNameOrEmpty.  They are different for inner classes.
                @SuppressWarnings("signature") // https://tinyurl.com/cfissue/658 for Names.toString
                @DotSeparatedIdentifiers String typeString = TypesUtils.getQualifiedName((DeclaredType) typeMirror);
                if (typeString == "<nulltype>") {
                    // TODO: verify this actually happens.
                    return void.class;
                }

                try {
                    return Class.forName(typeString);
                } catch (ClassNotFoundException | LinkageError e) {
                    return Object.class;
                }

            default:
                return Object.class;
        }
    }

    // Getters

    /**
     * Gets the fully qualified name for a provided type. It returns an empty name if type is an
     * anonymous type.
     *
     * @param type the declared type
     * @return the name corresponding to that type
     */
    public static @CanonicalNameOrEmpty @Interned String getQualifiedName(DeclaredType type) {
        TypeElement element = (TypeElement) type.asElement();
        return ElementUtils.getQualifiedName(element);
    }

    /**
     * Returns the simple type name, without annotations but including array brackets.
     *
     * @param type a type
     * @return the simple type name
     */
    public static String simpleTypeName(TypeMirror type) {
        switch (type.getKind()) {
            case ARRAY:
                return simpleTypeName(((ArrayType) type).getComponentType()) + "[]";
            case TYPEVAR:
                return ((TypeVariable) type).asElement().getSimpleName().toString();
            case DECLARED:
                return ((DeclaredType) type).asElement().getSimpleName().toString();
            case INTERSECTION:
                StringJoiner sjI = new StringJoiner(" & ");
                for (TypeMirror bound : ((IntersectionType) type).getBounds()) {
                    sjI.add(simpleTypeName(bound));
                }
                return sjI.toString();
            case NULL:
                return "<nulltype>";
            case VOID:
                return "void";
            case WILDCARD:
                WildcardType wildcard = (WildcardType) type;
                TypeMirror extendsBound = wildcard.getExtendsBound();
                TypeMirror superBound = wildcard.getSuperBound();
                return "?"
                        + (extendsBound != null ? " extends " + simpleTypeName(extendsBound) : "")
                        + (superBound != null ? " super " + simpleTypeName(superBound) : "");
            case UNION:
                StringJoiner sj = new StringJoiner(" | ");
                for (TypeMirror alternative : ((UnionType) type).getAlternatives()) {
                    sj.add(simpleTypeName(alternative));
                }
                return sj.toString();
            case PACKAGE:
                return "PACKAGE:" + type;
            default:
                if (type.getKind().isPrimitive()) {
                    return TypeAnnotationUtils.unannotatedType(type).toString();
                } else {
                    throw new BugInCF(
                            "simpleTypeName: unhandled type kind: %s, type: %s",
                            type.getKind(), type);
                }
        }
    }

    /**
     * Returns the binary name of a type.
     *
     * @param type a type
     * @return its binary name
     */
    public static @BinaryName String binaryName(TypeMirror type) {
        if (type.getKind() != TypeKind.DECLARED) {
            throw new BugInCF("Only declared types have a binary name");
        }
        return ElementUtils.getBinaryName((TypeElement) ((DeclaredType) type).asElement());
    }

    /**
     * Returns the type element for {@code type} if {@code type} is a class, interface, annotation
     * type, or enum. Otherwise, returns null.
     *
     * @param type whose element is returned
     * @return the type element for {@code type} if {@code type} is a class, interface, annotation
     *     type, or enum; otherwise, returns {@code null}
     */
    public static @Nullable TypeElement getTypeElement(TypeMirror type) {
        Element element = ((Type) type).asElement();
        if (element == null) {
            return null;
        }
        if (ElementUtils.isTypeElement(element)) {
            return (TypeElement) element;
        }
        return null;
    }

    /**
     * Given an array type, returns the type with all array levels stripped off.
     *
     * @param at an array type
     * @return the type with all array levels stripped off
     */
    public static TypeMirror getInnermostComponentType(ArrayType at) {
        TypeMirror result = at;
        while (result.getKind() == TypeKind.ARRAY) {
            result = ((ArrayType) result).getComponentType();
        }
        return result;
    }

    // Equality

    /**
     * Returns true iff the two arguments represent the same declared type, including type
     * arguments.
     *
     * <p>This method compares the canonical string representations of the types (via {@code
     * toString()}), which includes type arguments. For example, {@code List<String>} and {@code
     * List<Integer>} are considered different types by this method.
     *
     * <p>{@link javax.lang.model.util.Types#isSameType} would be more correct but requires a {@code
     * Types} object that is not available in all call sites. The {@code toString()} format is
     * implementation-defined, but is stable within a single javac version and sufficient for the
     * intended use.
     *
     * <p>This method exists because {@code Type.ClassType} does not override {@code equals}.
     *
     * @param t1 the first type to test
     * @param t2 the second type to test
     * @return whether the arguments are the same declared type, including type arguments
     * @deprecated This method is unused and will be removed. Comparing strings treats two different
     *     type variables with the same name as the same, so {@code List<T>} for two different
     *     {@code T}s compares equal. Use {@link javax.lang.model.util.Types#isSameType}, or {@link
     *     #areSameRawDeclaredType} if type arguments do not matter.
     */
    @Deprecated // 2026-12-06
    public static boolean areSameDeclaredTypes(Type.ClassType t1, Type.ClassType t2) {
        // Do a cheaper test first
        if (t1.tsym.name != t2.tsym.name) {
            return false;
        }
        // Type.ClassType.toString() includes type arguments and produces a canonical source-form
        // name. Types#isSameType would be more correct but is not available at all call sites.
        @SuppressWarnings("TypeToString")
        boolean sameType = t1.toString().equals(t2.toString());
        return sameType;
    }

    /**
     * Returns true iff the two arguments have the same raw declared type, ignoring type arguments.
     *
     * <p>This is for callers that have already established that type arguments are absent or
     * irrelevant (for example, annotation element values of type {@code Class<?>}, which cannot
     * carry type parameters in Java). It compares types by {@code tsym} identity — a single pointer
     * comparison — rather than building and comparing strings.
     *
     * <p>Do not use this method when type arguments matter: {@code List<String>} and {@code
     * List<Integer>} have the same {@code tsym} and this method returns {@code true} for them.
     *
     * @param t1 the first type to test
     * @param t2 the second type to test
     * @return whether the arguments have the same raw declared type, ignoring type arguments
     */
    public static boolean areSameRawDeclaredType(Type.ClassType t1, Type.ClassType t2) {
        // tsym is the unique TypeSymbol for the raw declared type, shared across all
        // parameterizations. Symbol objects are unique per type within a javac compilation
        // context but are not annotated @Interned, hence the suppression.
        @SuppressWarnings("interning:not.interned")
        boolean sameSymbol = t1.tsym == t2.tsym;
        return sameSymbol;
    }

    /**
     * Returns true iff the arguments are both the same primitive type.
     *
     * @param left a type
     * @param right a type
     * @return true if the arguments are the same primitive type
     */
    public static boolean areSamePrimitiveTypes(TypeMirror left, TypeMirror right) {
        if (!isPrimitive(left) || !isPrimitive(right)) {
            return false;
        }

        return (left.getKind() == right.getKind());
    }

    // Predicates

    /**
     * Returns true iff the type represents a java.lang.Object declared type.
     *
     * @param type the type to check
     * @return true iff type represents java.lang.Object
     */
    public static boolean isObject(TypeMirror type) {
        return isDeclaredOfName(type, "java.lang.Object");
    }

    /**
     * Return true iff the type represents a java.lang.Class declared type.
     *
     * @param type the type to check
     * @return true iff type represents java.lang.Class
     */
    public static boolean isClass(TypeMirror type) {
        return isDeclaredOfName(type, "java.lang.Class");
    }

    /**
     * Returns true iff the type represents a java.lang.String declared type.
     *
     * @param type the type to check
     * @return true iff type represents java.lang.String
     */
    public static boolean isString(TypeMirror type) {
        return isDeclaredOfName(type, "java.lang.String");
    }

    /**
     * Returns true if the type is either {@code boolean} (primitive type) or {@code
     * java.lang.Boolean}.
     *
     * @param type the type to check
     * @return true iff type represents a boolean type
     */
    public static boolean isBooleanType(TypeMirror type) {
        return type.getKind() == TypeKind.BOOLEAN || isDeclaredOfName(type, "java.lang.Boolean");
    }

    /**
     * Returns true if the type is {@code char} or {@code Character}.
     *
     * @param type a type
     * @return true if the type is {@code char} or {@code Character}
     */
    public static boolean isCharType(TypeMirror type) {
        return type.getKind() == TypeKind.CHAR || isDeclaredOfName(type, "java.lang.Character");
    }

    /**
     * Returns true iff the type represents a declared type of the given qualified name.
     *
     * @param type the type
     * @param qualifiedName the name to check {@code type} against
     * @return true iff type represents a declared type of the qualified name
     */
    public static boolean isDeclaredOfName(TypeMirror type, CharSequence qualifiedName) {
        return type.getKind() == TypeKind.DECLARED
                && getQualifiedName((DeclaredType) type).contentEquals(qualifiedName);
    }

    /**
     * Returns true iff the type represents a declared type whose fully-qualified name is any of the
     * given names.
     *
     * @param type the type
     * @param qualifiedNames fully-qualified type names to check for
     * @return true iff type represents a declared type whose fully-qualified name is one of the
     *     given names
     */
    public static boolean isDeclaredOfName(TypeMirror type, Collection<String> qualifiedNames) {
        return type.getKind() == TypeKind.DECLARED
                && qualifiedNames.contains(getQualifiedName((DeclaredType) type));
    }

    /**
     * Returns true iff the {@code type} represents a boxed primitive type.
     *
     * @param type the type to check
     * @return true iff type represents a boxed primitive type
     */
    public static boolean isBoxedPrimitive(TypeMirror type) {
        return TypeKindUtils.boxedToTypeKind(type) != null;
    }

    /**
     * Returns true iff this is an immutable type in the JDK.
     *
     * <p>This does not use immutability annotations and always returns false for user-defined
     * classes.
     *
     * @param type the type to check
     * @return true iff this is an immutable type in the JDK
     */
    public static boolean isImmutableTypeInJdk(TypeMirror type) {
        return isPrimitive(type)
                || (type.getKind() == TypeKind.DECLARED
                        && ImmutableTypes.isImmutable(getQualifiedName((DeclaredType) type)));
    }

    /**
     * Returns true iff type represents a Throwable type (e.g. Exception, Error).
     *
     * @param type the type to check
     * @return true iff type represents a Throwable type (e.g. Exception, Error)
     * @deprecated This method is unused and will be removed.
     */
    @Deprecated // 2026-11-12
    public static boolean isThrowable(TypeMirror type) {
        while (type != null && type.getKind() == TypeKind.DECLARED) {
            DeclaredType dt = (DeclaredType) type;
            TypeElement elem = (TypeElement) dt.asElement();
            Name name = elem.getQualifiedName();
            if (InternalUtils.sameName(name, "java.lang.Throwable")) {
                return true;
            }
            type = elem.getSuperclass();
        }
        return false;
    }

    /**
     * Returns true iff the argument is an anonymous type.
     *
     * @param type the type to check
     * @return whether the argument is an anonymous type
     * @see ElementUtils#isAnonymous(Element)
     * @see TreeUtils#isAnonymousClass(ClassTree)
     */
    public static boolean isAnonymous(TypeMirror type) {
        return (type instanceof DeclaredType)
                && ElementUtils.isAnonymous(((DeclaredType) type).asElement());
    }

    /**
     * Returns true iff the argument is a primitive type.
     *
     * @param type the type to check
     * @return whether the argument is a primitive type
     */
    public static boolean isPrimitive(TypeMirror type) {
        return type.getKind().isPrimitive();
    }

    /**
     * Returns true iff the argument is a primitive type or a boxed primitive type.
     *
     * @param type a type
     * @return true if the argument is a primitive type or a boxed primitive type
     */
    public static boolean isPrimitiveOrBoxed(TypeMirror type) {
        return isPrimitive(type) || isBoxedPrimitive(type);
    }

    /**
     * Returns true iff the argument is a primitive numeric type.
     *
     * @param type a type
     * @return true if the argument is a primitive numeric type
     */
    public static boolean isNumeric(TypeMirror type) {
        return TypeKindUtils.isNumeric(type.getKind());
    }

    /**
     * Returns true iff the argument is a boxed numeric type.
     *
     * @param type a type
     * @return true if the argument is a boxed numeric type
     */
    public static boolean isNumericBoxed(TypeMirror type) {
        TypeKind boxedPrimitiveKind = TypeKindUtils.boxedToTypeKind(type);
        return boxedPrimitiveKind != null && TypeKindUtils.isNumeric(boxedPrimitiveKind);
    }

    /**
     * Returns true iff the argument is an integral primitive type.
     *
     * @param type a type
     * @return true if the argument is an integral primitive type
     */
    public static boolean isIntegralPrimitive(TypeMirror type) {
        return TypeKindUtils.isIntegral(type.getKind());
    }

    /**
     * Returns true if the argument TypeMirror is a (possibly boxed) integral type.
     *
     * @param type the type to inspect
     * @return true if type is an integral type
     */
    public static boolean isIntegralPrimitiveOrBoxed(TypeMirror type) {
        TypeKind kind = TypeKindUtils.primitiveOrBoxedToTypeKind(type);
        return kind != null && TypeKindUtils.isIntegral(kind);
    }

    /**
     * Returns true iff the argument is an integral primitive type.
     *
     * @param type a type
     * @return true if the argument is an integral primitive type
     */
    public static boolean isIntegralNumericPrimitive(TypeMirror type) {
        return TypeKindUtils.isIntegralNumeric(type.getKind());
    }

    /**
     * Returns true if the argument TypeMirror is a (possibly boxed) integral type, excluding char
     * and Character which do not print as numbers.
     *
     * @param type the type to inspect
     * @return true if type is an integral numeric type
     */
    public static boolean isIntegralNumericOrBoxed(TypeMirror type) {
        TypeKind kind = TypeKindUtils.primitiveOrBoxedToTypeKind(type);
        return kind != null && TypeKindUtils.isIntegralNumeric(kind);
    }

    /**
     * Returns true if declaredType is a Class that is used to box primitive type (e.g.
     * declaredType=java.lang.Double and primitiveType=22.5d )
     *
     * @param declaredType a type that might be a boxed type
     * @param primitiveType a type that might be a primitive type
     * @return true if {@code declaredType} is a box of {@code primitiveType}
     */
    public static boolean isBoxOf(TypeMirror declaredType, TypeMirror primitiveType) {
        TypeKind boxedPrimitiveKind = TypeKindUtils.boxedToTypeKind(declaredType);
        return boxedPrimitiveKind == primitiveType.getKind();
    }

    /**
     * Returns true iff the argument is a boxed floating point type.
     *
     * @param type type to test
     * @return true if the argument is a boxed floating point type
     */
    public static boolean isBoxedFloating(TypeMirror type) {
        TypeKind boxedPrimitiveKind = TypeKindUtils.boxedToTypeKind(type);
        return boxedPrimitiveKind != null && TypeKindUtils.isFloatingPoint(boxedPrimitiveKind);
    }

    /**
     * Returns true iff the argument is a primitive floating point type.
     *
     * @param type type mirror
     * @return true if the argument is a primitive floating point type
     */
    public static boolean isFloatingPrimitive(TypeMirror type) {
        return TypeKindUtils.isFloatingPoint(type.getKind());
    }

    /**
     * Returns true if the argument TypeMirror is a (possibly boxed) floating point type.
     *
     * @param type the type to inspect
     * @return true if type is a floating point type
     */
    public static boolean isFloatingPoint(TypeMirror type) {
        TypeKind kind = TypeKindUtils.primitiveOrBoxedToTypeKind(type);
        return kind != null && TypeKindUtils.isFloatingPoint(kind);
    }

    /**
     * Returns true if a TypeMirror represents a class type.
     *
     * @param type a type that might be a class type
     * @return true if {@code} is a class type
     */
    public static boolean isClassType(TypeMirror type) {
        return (type instanceof Type.ClassType);
    }

    /**
     * Returns true if {@code type} is a functional interface type (as defined in JLS 9.8).
     *
     * @param type possible functional interface type
     * @param env the processing environment
     * @return true if {@code type} is a functional interface type (as defined in JLS 9.8)
     */
    public static boolean isFunctionalInterface(TypeMirror type, ProcessingEnvironment env) {
        Context ctx = ((JavacProcessingEnvironment) env).getContext();
        com.sun.tools.javac.code.Types javacTypes = com.sun.tools.javac.code.Types.instance(ctx);
        return javacTypes.isFunctionalInterface((Type) type);
    }

    /**
     * Returns true if the given type is a compound type.
     *
     * @param type a type
     * @return true if the given type is a compound type
     */
    public static boolean isCompoundType(TypeMirror type) {
        switch (type.getKind()) {
            case ARRAY:
            case EXECUTABLE:
            case INTERSECTION:
            case UNION:
            case TYPEVAR:
            case WILDCARD:
                return true;

            case DECLARED:
                DeclaredType declaredType = (DeclaredType) type;
                return !declaredType.getTypeArguments().isEmpty();

            default:
                return false;
        }
    }

    /**
     * Returns true if {@code type} has an enclosing type.
     *
     * @param type type to checker
     * @return true if {@code type} has an enclosing type
     */
    public static boolean hasEnclosingType(TypeMirror type) {
        Type e = ((Type) type).getEnclosingType();
        return e.getKind() != TypeKind.NONE;
    }

    // Type variables and wildcards

    /**
     * If the argument is a bounded TypeVariable or WildcardType, return its non-variable,
     * non-wildcard upper bound. Otherwise, return the type itself.
     *
     * @param type a type
     * @return the non-variable, non-wildcard upper bound of a type, if it has one, or itself if it
     *     has no bounds
     */
    public static TypeMirror upperBound(TypeMirror type) {
        do {
            if (type instanceof TypeVariable) {
                TypeVariable tvar = (TypeVariable) type;
                if (tvar.getUpperBound() != null) {
                    type = tvar.getUpperBound();
                } else {
                    break;
                }
            } else if (type instanceof WildcardType) {
                WildcardType wc = (WildcardType) type;
                if (wc.getExtendsBound() != null) {
                    type = wc.getExtendsBound();
                } else {
                    break;
                }
            } else {
                break;
            }
        } while (true);
        return type;
    }

    /**
     * Returns the type to which unboxing conversion (JLS 5.1.8) applies for {@code type}: {@code
     * type} itself, or, if {@code type} is a type variable, wildcard, or intersection type, the
     * boxed primitive type among its bounds. javac unboxes such a type through its bound, so {@code
     * x++} and {@code x + 1} compile when {@code x} has type {@code N} and {@code <N extends
     * Integer>}.
     *
     * @param type a type
     * @return the boxed primitive type among the bounds of {@code type}, or {@code type} itself
     *     (its non-variable, non-wildcard upper bound) if it has no such bound
     */
    public static TypeMirror boxedPrimitiveBound(TypeMirror type) {
        TypeMirror bound = upperBound(type);
        if (bound.getKind() == TypeKind.INTERSECTION) {
            for (TypeMirror b : ((IntersectionType) bound).getBounds()) {
                if (isBoxedPrimitive(b)) {
                    return b;
                }
            }
        }
        return bound;
    }

    /**
     * Returns the type parameter for this wildcard from the underlying type's bound field. This
     * field is sometimes null, in that case this method will return null.
     *
     * @param wildcard wildcard type
     * @return the TypeParameterElement the wildcard is an argument to, {@code null} otherwise
     */
    public static @Nullable TypeParameterElement wildcardToTypeParam(WildcardType wildcard) {
        return wildcardToTypeParam((Type.WildcardType) wildcard);
    }

    /**
     * Returns the type parameter for this wildcard from the underlying type's bound field. This
     * field is sometimes null, in that case this method will return null.
     *
     * @param wildcard wildcard type
     * @return the TypeParameterElement the wildcard is an argument to, {@code null} otherwise
     */
    public static @Nullable TypeParameterElement wildcardToTypeParam(Type.WildcardType wildcard) {

        final Element typeParamElement;
        if (wildcard.bound != null) {
            typeParamElement = wildcard.bound.asElement();
        } else {
            typeParamElement = null;
        }

        return (TypeParameterElement) typeParamElement;
    }

    /**
     * Version of com.sun.tools.javac.code.Types.wildUpperBound(Type) that works with both jdk8
     * (called upperBound there) and jdk8u.
     */
    // TODO: contrast to upperBound.
    public static Type wildUpperBound(TypeMirror tm, ProcessingEnvironment env) {
        Type t = (Type) tm;
        if (t.hasTag(TypeTag.WILDCARD)) {
            Context context = ((JavacProcessingEnvironment) env).getContext();
            Type.WildcardType w = (Type.WildcardType) TypeAnnotationUtils.unannotatedType(t);
            if (w.isSuperBound()) { // returns true if w is unbound
                Symtab syms = Symtab.instance(context);
                // w.bound is null if the wildcard is from bytecode.
                return w.bound == null ? syms.objectType : w.bound.getUpperBound();
            } else {
                return wildUpperBound(w.type, env);
            }
        } else {
            return TypeAnnotationUtils.unannotatedType(t);
        }
    }

    /**
     * Returns the {@code DeclaredType} for {@code java.lang.Object}.
     *
     * @param env {@link ProcessingEnvironment}
     * @return the {@code DeclaredType} for {@code java.lang.Object}
     */
    public static DeclaredType getObjectTypeMirror(ProcessingEnvironment env) {
        Context context = ((JavacProcessingEnvironment) env).getContext();
        Symtab syms = Symtab.instance(context);
        return (DeclaredType) syms.objectType;
    }

    /**
     * Returns the lower bound of {@code typeVariable}. If it does not have a lower bound, returns
     * the null type.
     *
     * @param typeVariable a type variable
     * @param env the proceProcessingEnvironment
     * @return the lower bound of {@code typeVariable} or the null type
     */
    public static TypeMirror getTypeVariableLowerBound(
            TypeVariable typeVariable, ProcessingEnvironment env) {
        TypeMirror lb = typeVariable.getLowerBound();
        if (lb != null) {
            return lb;
        }

        // Use bottom type to ensure there is a lower bound.
        Context context = ((JavacProcessingEnvironment) env).getContext();
        Symtab syms = Symtab.instance(context);
        return syms.botType;
    }

    /**
     * Version of com.sun.tools.javac.code.Types.wildLowerBound(Type) that works with both jdk8
     * (called upperBound there) and jdk8u.
     */
    public static Type wildLowerBound(TypeMirror tm, ProcessingEnvironment env) {
        Type t = (Type) tm;
        if (t.hasTag(TypeTag.WILDCARD)) {
            Context context = ((JavacProcessingEnvironment) env).getContext();
            Symtab syms = Symtab.instance(context);
            Type.WildcardType w = (Type.WildcardType) TypeAnnotationUtils.unannotatedType(t);
            return w.isExtendsBound() ? syms.botType : wildLowerBound(w.type, env);
        } else {
            return TypeAnnotationUtils.unannotatedType(t);
        }
    }

    /**
     * Given a bounded type (wildcard or typevar) get the concrete type of its upper bound. If the
     * bounded type extends other bounded types, this method will iterate through their bounds until
     * a class, interface, or intersection is found.
     *
     * @return a type that is not a wildcard or typevar, or {@code null} if this type is an
     *     unbounded wildcard
     */
    public static @Nullable TypeMirror findConcreteUpperBound(TypeMirror boundedType) {
        TypeMirror effectiveUpper = boundedType;
        outerLoop:
        while (true) {
            switch (effectiveUpper.getKind()) {
                case WILDCARD:
                    effectiveUpper =
                            ((javax.lang.model.type.WildcardType) effectiveUpper).getExtendsBound();
                    if (effectiveUpper == null) {
                        return null;
                    }
                    break;

                case TYPEVAR:
                    effectiveUpper = ((TypeVariable) effectiveUpper).getUpperBound();
                    break;

                default:
                    break outerLoop;
            }
        }
        return effectiveUpper;
    }

    // For Wildcards, isSuperBound() and isExtendsBound() will return true if isUnbound() does.
    // But don't use isUnbound(), because as of Java 18, it returns true for "? extends Object".

    /**
     * Returns true if {@code type} is an unbounded wildcard.
     *
     * @param type the type to check
     * @return true if the given type is an unbounded wildcard
     */
    public static boolean hasNoExplicitBound(TypeMirror type) {
        return type.getKind() == TypeKind.WILDCARD
                && ((Type.WildcardType) type).kind == BoundKind.UNBOUND;
    }

    /**
     * Returns true if {@code type} is a wildcard with an explicit super bound.
     *
     * @param type the {@code type} to test
     * @return true if {@code type} is explicitly super bounded
     */
    public static boolean hasExplicitSuperBound(TypeMirror type) {
        return type.getKind() == TypeKind.WILDCARD
                && !hasNoExplicitBound(type)
                && ((Type.WildcardType) type).isSuperBound();
    }

    /**
     * Returns true if {@code type} is a wildcard with an explicit extends bound.
     *
     * @param type the type to test
     * @return true if {@code type} is a wildcard with an explicit extends bound
     */
    public static boolean hasExplicitExtendsBound(TypeMirror type) {
        return type.getKind() == TypeKind.WILDCARD
                && !hasNoExplicitBound(type)
                && ((Type.WildcardType) type).isExtendsBound();
    }

    /**
     * Returns true if this type is super bounded or unbounded.
     *
     * @param wildcardType the wildcard type to test
     * @return true if this type is super bounded or unbounded
     */
    public static boolean isUnboundedOrSuperBounded(WildcardType wildcardType) {
        return ((Type.WildcardType) wildcardType).isSuperBound();
    }

    /**
     * Returns true if this type is extends bounded or unbounded.
     *
     * @param wildcardType the wildcard type to test
     * @return true if this type is extends bounded or unbounded
     */
    public static boolean isUnboundedOrExtendsBounded(WildcardType wildcardType) {
        return ((Type.WildcardType) wildcardType).isExtendsBound();
    }

    /**
     * Returns true if the erased type of {@code subtype} is a subtype of the erased type of {@code
     * supertype}.
     *
     * @param subtype possible subtype
     * @param supertype possible supertype
     * @param types a Types object
     * @return true if the erased type of subtype is a subtype of the erased type of supertype
     */
    public static boolean isErasedSubtype(TypeMirror subtype, TypeMirror supertype, Types types) {
        return types.isSubtype(types.erasure(subtype), types.erasure(supertype));
    }

    /**
     * Returns true if {@code type} is a type variable created during capture conversion.
     *
     * @param type a type mirror
     * @return true if {@code type} is a type variable created during capture conversion
     */
    public static boolean isCapturedTypeVariable(TypeMirror type) {
        if (type.getKind() != TypeKind.TYPEVAR) {
            return false;
        }
        return ((Type.TypeVar) TypeAnnotationUtils.unannotatedType(type)).isCaptured();
    }

    /**
     * If {@code typeVar} is a captured type variable, then returns its underlying wildcard;
     * otherwise returns {@code null}.
     *
     * @param typeVar a type variable that might be a captured type variable
     * @return {@code typeVar} is a captured type variable, then returns its underlying wildcard;
     *     otherwise returns {@code null}
     */
    public static @Nullable WildcardType getCapturedWildcard(TypeVariable typeVar) {
        if (isCapturedTypeVariable(typeVar)) {
            return ((CapturedType) TypeAnnotationUtils.unannotatedType(typeVar)).wildcard;
        }
        return null;
    }

    // Least upper bound and greatest lower bound

    /**
     * Returns the least upper bound of two {@link TypeMirror}s, ignoring any annotations on the
     * types.
     *
     * <p>Wrapper around Types.lub to add special handling for null types, primitives, and
     * wildcards.
     *
     * @param tm1 a {@link TypeMirror}
     * @param tm2 a {@link TypeMirror}
     * @param processingEnv the {@link ProcessingEnvironment} to use
     * @return the least upper bound of {@code tm1} and {@code tm2}
     */
    public static TypeMirror leastUpperBound(
            TypeMirror tm1, TypeMirror tm2, ProcessingEnvironment processingEnv) {
        Type t1 = TypeAnnotationUtils.unannotatedType(tm1);
        Type t2 = TypeAnnotationUtils.unannotatedType(tm2);
        // Handle the 'null' type manually (not done by types.lub).
        if (t1.getKind() == TypeKind.NULL) {
            return t2;
        }
        if (t2.getKind() == TypeKind.NULL) {
            return t1;
        }
        if (t1.getKind() == TypeKind.WILDCARD) {
            WildcardType wc1 = (WildcardType) t1;
            t1 = (Type) wc1.getExtendsBound();
            if (t1 == null) {
                // Implicit upper bound of java.lang.Object
                Elements elements = processingEnv.getElementUtils();
                return elements.getTypeElement("java.lang.Object").asType();
            }
        }
        if (t2.getKind() == TypeKind.WILDCARD) {
            WildcardType wc2 = (WildcardType) t2;
            t2 = (Type) wc2.getExtendsBound();
            if (t2 == null) {
                // Implicit upper bound of java.lang.Object
                Elements elements = processingEnv.getElementUtils();
                return elements.getTypeElement("java.lang.Object").asType();
            }
        }
        JavacProcessingEnvironment javacEnv = (JavacProcessingEnvironment) processingEnv;
        com.sun.tools.javac.code.Types types =
                com.sun.tools.javac.code.Types.instance(javacEnv.getContext());
        if (types.isSameType(t1, t2)) {
            // Special case if the two types are equal.
            return t1;
        }
        // Special case for primitives.
        if (isPrimitive(t1) || isPrimitive(t2)) {
            // NOTE: we need to know which type is primitive because e.g. int and Integer
            // are assignable to each other.
            if (isPrimitive(t1) && types.isAssignable(t1, t2)) {
                return t2;
            } else if (isPrimitive(t2) && types.isAssignable(t2, t1)) {
                return t1;
            } else {
                Elements elements = processingEnv.getElementUtils();
                return elements.getTypeElement("java.lang.Object").asType();
            }
        }

        try {
            return types.lub(t1, t2);
        } catch (Exception e) {
            // typetools issue #3025: In at least Java 8/9, types.lub throws an NPE
            // on capture/wildcard combinations, see test case
            // checker/tests/nullness/generics/Issue3025.java.
            // Using j.l.Object is too coarse in case the type actually matters.
            // This problem doesn't exist anymore in Java 11+, so let's
            // see whether this is a problem for anyone in practice.
            Elements elements = processingEnv.getElementUtils();
            return elements.getTypeElement("java.lang.Object").asType();
        }
    }

    /**
     * Returns the greatest lower bound of two {@link TypeMirror}s, ignoring any annotations on the
     * types.
     *
     * <p>Wrapper around Types.glb to add special handling for null types, primitives, and
     * wildcards.
     *
     * @param tm1 a {@link TypeMirror}
     * @param tm2 a {@link TypeMirror}
     * @param processingEnv the {@link ProcessingEnvironment} to use
     * @return the greatest lower bound of {@code tm1} and {@code tm2}
     */
    public static TypeMirror greatestLowerBound(
            TypeMirror tm1, TypeMirror tm2, ProcessingEnvironment processingEnv) {
        Type t1 = TypeAnnotationUtils.unannotatedType(tm1);
        Type t2 = TypeAnnotationUtils.unannotatedType(tm2);
        JavacProcessingEnvironment javacEnv = (JavacProcessingEnvironment) processingEnv;
        com.sun.tools.javac.code.Types types =
                com.sun.tools.javac.code.Types.instance(javacEnv.getContext());
        if (types.isSameType(t1, t2)) {
            // Special case if the two types are equal.
            return t1;
        }
        // Handle the 'null' type manually.
        if (t1.getKind() == TypeKind.NULL) {
            return t1;
        }
        if (t2.getKind() == TypeKind.NULL) {
            return t2;
        }
        // Special case for primitives.
        if (isPrimitive(t1) || isPrimitive(t2)) {
            if (types.isAssignable(t1, t2)) {
                return t1;
            } else if (types.isAssignable(t2, t1)) {
                return t2;
            } else {
                // Javac types.glb returns TypeKind.Error when the GLB does
                // not exist, but we can't create one.  Use TypeKind.NONE
                // instead.
                return processingEnv.getTypeUtils().getNoType(TypeKind.NONE);
            }
        }
        if (t1.getKind() == TypeKind.WILDCARD) {
            return t2;
        }
        if (t2.getKind() == TypeKind.WILDCARD) {
            return t1;
        }

        // If neither type is a primitive type, null type, or wildcard
        // and if the types are not the same, use javac types.glb
        return types.glb(t1, t2);
    }

    /**
     * Returns the most specific type from the list, or null if none exists.
     *
     * @param typeMirrors a list of types
     * @param processingEnv the {@link ProcessingEnvironment} to use
     * @return the most specific of the types, or null if none exists
     */
    public static @Nullable TypeMirror mostSpecific(
            List<TypeMirror> typeMirrors, ProcessingEnvironment processingEnv) {
        if (typeMirrors.size() == 1) {
            return typeMirrors.get(0);
        } else {
            JavacProcessingEnvironment javacEnv = (JavacProcessingEnvironment) processingEnv;
            com.sun.tools.javac.code.Types types =
                    com.sun.tools.javac.code.Types.instance(javacEnv.getContext());
            com.sun.tools.javac.util.List<Type> typeList = typeMirrorListToTypeList(typeMirrors);
            Type glb = types.glb(typeList);
            for (Type candidate : typeList) {
                if (types.isSameType(glb, candidate)) {
                    return candidate;
                }
            }
            return null;
        }
    }

    /**
     * Given a list of TypeMirror, return a list of Type.
     *
     * @param typeMirrors a list of TypeMirrors
     * @return the argument, converted to a javac list
     */
    private static com.sun.tools.javac.util.List<Type> typeMirrorListToTypeList(
            List<TypeMirror> typeMirrors) {
        @SuppressWarnings("nullness:type.arguments.not.inferred") // Poly + inference bug.
        List<Type> typeList = CollectionsPlume.mapList(Type.class::cast, typeMirrors);
        return com.sun.tools.javac.util.List.from(typeList);
    }

    // Substitutions

    /**
     * Returns the return type of a method, given the receiver of the method call.
     *
     * @param methodElement a method
     * @param substitutedReceiverType the receiver type, after substitution
     * @param env the environment
     * @return the return type of the method
     */
    public static TypeMirror substituteMethodReturnType(
            Element methodElement, TypeMirror substitutedReceiverType, ProcessingEnvironment env) {
        return ((Type) memberType(methodElement, substitutedReceiverType, env)).getReturnType();
    }

    /**
     * Returns the type of a field or method as a member of the given type. Unlike {@link
     * javax.lang.model.util.Types#asMemberOf}, this method permits any type, and returns the
     * declared type of an element that is static or not a member of the given type.
     *
     * @param element a field or method
     * @param receiverType the type of the receiver of the access to {@code element}
     * @param env the environment
     * @return the type of {@code element} as a member of {@code receiverType}
     */
    public static TypeMirror memberType(
            Element element, TypeMirror receiverType, ProcessingEnvironment env) {
        com.sun.tools.javac.code.Types types =
                com.sun.tools.javac.code.Types.instance(InternalUtils.getJavacContext(env));
        return types.memberType((Type) receiverType, (Symbol) element);
    }

    /**
     * Returns {@code type} as {@code superType} if {@code superType} is a super type of {@code
     * type}; otherwise, null.
     *
     * @return {@code type} as {@code superType} if {@code superType} is a super type of {@code
     *     type}; otherwise, null
     */
    public static @Nullable TypeMirror asSuper(
            TypeMirror type, TypeMirror superType, ProcessingEnvironment env) {
        Context ctx = ((JavacProcessingEnvironment) env).getContext();
        com.sun.tools.javac.code.Types javacTypes = com.sun.tools.javac.code.Types.instance(ctx);
        return javacTypes.asSuper((Type) type, ((Type) superType).tsym);
    }

    /**
     * Returns the enclosing type of a type whose element is {@code memberClass}, as a declared type
     * if possible. For an inner class instance creation such as {@code t.new Inner()}, javac uses
     * the type of the enclosing instance as the enclosing type of {@code Inner}, also if it is a
     * type variable or an intersection type. For such an enclosing type, this method returns its
     * supertype that is the class that declares {@code memberClass}. Otherwise, it returns {@code
     * enclosingType}.
     *
     * @param enclosingType the enclosing type of a type whose element is {@code memberClass}
     * @param memberClass the element of the type whose enclosing type is {@code enclosingType}
     * @param env the processing environment
     * @return {@code enclosingType} as the class that declares {@code memberClass} if {@code
     *     enclosingType} is a type variable or an intersection type; otherwise, {@code
     *     enclosingType}
     */
    public static TypeMirror enclosingTypeAsDeclaringClass(
            TypeMirror enclosingType, TypeElement memberClass, ProcessingEnvironment env) {
        if (enclosingType.getKind() != TypeKind.TYPEVAR
                && enclosingType.getKind() != TypeKind.INTERSECTION) {
            return enclosingType;
        }
        TypeElement declaringClass = ElementUtils.strictEnclosingTypeElement(memberClass);
        if (declaringClass == null) {
            return enclosingType;
        }
        TypeMirror asDeclaringClass = asSuper(enclosingType, declaringClass.asType(), env);
        return asDeclaringClass == null ? enclosingType : asDeclaringClass;
    }

    /**
     * Returns the superclass of the given class. Returns null if there is not one.
     *
     * @param type a type
     * @param types type utilities
     * @return the superclass of the given class, or null
     */
    public static @Nullable TypeMirror getSuperclass(TypeMirror type, Types types) {
        List<? extends TypeMirror> superTypes = types.directSupertypes(type);
        for (TypeMirror t : superTypes) {
            // ignore interface types
            if (!(t instanceof ClassType)) {
                continue;
            }
            ClassType tt = (ClassType) t;
            if (!tt.isInterface()) {
                return t;
            }
        }
        return null;
    }

    /**
     * Returns the superclass the given type. If there is no superclass the first interface returned
     * by {@link Types#directSupertypes(TypeMirror)} is returned. If the type has neither a
     * superclass nor a superinterface, then null is returned.
     *
     * @param type a type
     * @param types type utilities
     * @return the superclass or super interface of the given type, or null
     */
    public static @Nullable DeclaredType getSuperClassOrInterface(TypeMirror type, Types types) {
        List<? extends TypeMirror> superTypes = types.directSupertypes(type);
        for (TypeMirror t : superTypes) {
            if (t.getKind() == TypeKind.DECLARED) {
                return (DeclaredType) t;
            }
        }
        return null;
    }

    /**
     * Returns the type of primitive conversion from {@code from} to {@code to}.
     *
     * @param from a primitive type
     * @param to a primitive type
     * @return the type of primitive conversion from {@code from} to {@code to}
     */
    public static TypeKindUtils.PrimitiveConversionKind getPrimitiveConversionKind(
            PrimitiveType from, PrimitiveType to) {
        return TypeKindUtils.getPrimitiveConversionKind(from.getKind(), to.getKind());
    }

    /**
     * Returns a new type mirror with the same type as {@code type} where all the type variables in
     * {@code typeVariables} have been substituted with the type arguments in {@code typeArgs}.
     *
     * <p>This is a wrapper around {@link com.sun.tools.javac.code.Types#subst(Type,
     * com.sun.tools.javac.util.List, com.sun.tools.javac.util.List)}.
     *
     * @param type type to do substitution in
     * @param typeVariables type variables that should be replaced with the type mirror at the same
     *     index of {@code typeArgs}
     * @param typeArgs type mirrors that should replace the type variable at the same index of
     *     {@code typeVariables}
     * @param env processing environment
     * @return a new type mirror with the same type as {@code type} where all the type variables in
     *     {@code typeVariables} have been substituted with the type arguments in {@code typeArgs}
     */
    public static TypeMirror substitute(
            TypeMirror type,
            List<? extends TypeMirror> typeVariables,
            List<? extends TypeMirror> typeArgs,
            ProcessingEnvironment env) {
        @SuppressWarnings("nullness:type.arguments.not.inferred") // Poly + inference bug.
        List<Type> newP = CollectionsPlume.mapList(Type.class::cast, typeVariables);
        @SuppressWarnings("nullness:type.arguments.not.inferred") // Poly + inference bug.
        List<Type> newT = CollectionsPlume.mapList(Type.class::cast, typeArgs);

        JavacProcessingEnvironment javacEnv = (JavacProcessingEnvironment) env;
        com.sun.tools.javac.code.Types types =
                com.sun.tools.javac.code.Types.instance(javacEnv.getContext());
        return types.subst(
                (Type) type,
                com.sun.tools.javac.util.List.from(newP),
                com.sun.tools.javac.util.List.from(newT));
    }

    /**
     * Returns the depth of an array type.
     *
     * @param arrayType an array type
     * @return the depth of {@code arrayType}
     */
    public static int getArrayDepth(TypeMirror arrayType) {
        int counter = 0;
        TypeMirror type = arrayType;
        while (type.getKind() == TypeKind.ARRAY) {
            ++counter;
            type = ((ArrayType) type).getComponentType();
        }
        return counter;
    }

    /**
     * If {@code typeMirror} is a wildcard, returns a fresh type variable that will be used as a
     * captured type variable for it. If {@code typeMirror} is not a wildcard, returns {@code
     * typeMirror}.
     *
     * @param typeMirror a type
     * @param env processing environment
     * @return a fresh type variable if {@code typeMirror} is a wildcard, otherwise {@code
     *     typeMirror}
     */
    public static TypeMirror freshTypeVariable(TypeMirror typeMirror, ProcessingEnvironment env) {
        JavacProcessingEnvironment javacEnv = (JavacProcessingEnvironment) env;
        com.sun.tools.javac.code.Types types =
                com.sun.tools.javac.code.Types.instance(javacEnv.getContext());
        return types.freshTypeVariables(com.sun.tools.javac.util.List.of((Type) typeMirror)).head;
    }

    /**
     * Creates a fresh type variable with bounds {@code upper} and {@code lower}.
     *
     * @param upper the upper bound to use, or if {@code null}, then {@code Object} is the upper
     *     bound
     * @param lower the lower bound to use, or if {@code null}, then {@code NullType} is the lower
     *     bound
     * @param env processing environment
     * @return a fresh type variable
     */
    public static TypeMirror freshTypeVariable(
            @Nullable TypeMirror upper, @Nullable TypeMirror lower, ProcessingEnvironment env) {
        JavacProcessingEnvironment javacEnv = (JavacProcessingEnvironment) env;
        Names names = Names.instance(javacEnv.getContext());
        Symtab syms = Symtab.instance(javacEnv.getContext());
        com.sun.tools.javac.util.Name capturedName = names.fromString("<captured wildcard>");
        WildcardType wildcardType = null;
        if (lower != null
                && (lower.getKind() == TypeKind.ARRAY
                        || lower.getKind() == TypeKind.DECLARED
                        || lower.getKind() == TypeKind.TYPEVAR)) {
            wildcardType = env.getTypeUtils().getWildcardType(null, lower);
        } else if (upper != null
                && (upper.getKind() == TypeKind.ARRAY
                        || upper.getKind() == TypeKind.DECLARED
                        || upper.getKind() == TypeKind.TYPEVAR)) {
            wildcardType = env.getTypeUtils().getWildcardType(upper, null);
        } else {
            wildcardType = env.getTypeUtils().getWildcardType(null, null);
        }
        if (lower == null) {
            lower = syms.botType;
        }
        if (upper == null) {
            upper = syms.objectType;
        }
        return new CapturedType(
                capturedName,
                syms.noSymbol,
                (Type) upper,
                (Type) lower,
                (Type.WildcardType) wildcardType);
    }

    /**
     * The {@code TypeVar.setUpperBound(Type)} method, or null if this JDK does not have it. It does
     * not exist on JDK 8, nor on some builds of JDK 9 to 12.
     */
    private static final @Nullable Method TYPEVAR_SETUPPERBOUND;

    /**
     * The {@code TypeVar.bound} field, which holds the upper bound on a JDK that has no {@code
     * setUpperBound} method; null otherwise.
     */
    private static final @Nullable Field TYPEVAR_BOUND;

    static {
        // Look for the method rather than branching on the JDK version: some builds of JDK 9 to
        // 12 lack it.
        Method setUpperBound;
        try {
            setUpperBound = Type.TypeVar.class.getMethod("setUpperBound", Type.class);
        } catch (NoSuchMethodException e) {
            setUpperBound = null;
        }
        if (setUpperBound != null) {
            TYPEVAR_SETUPPERBOUND = setUpperBound;
            TYPEVAR_BOUND = null;
        } else {
            TYPEVAR_SETUPPERBOUND = null;
            try {
                TYPEVAR_BOUND = Type.TypeVar.class.getField("bound");
            } catch (NoSuchFieldException e) {
                throw new BugInCF("Cannot access the upper bound of TypeVar", e);
            }
        }
    }

    /**
     * Substitutes {@code freshTypeVariables} for {@code typeVariables} in the bounds of each type
     * variable in {@code freshTypeVariables}, by side effect. Afterward, a bound that referred to
     * the type variable at index i refers to the fresh type variable at index i instead, which may
     * be the bounded type variable itself or another one in the list. {@link #substitute} cannot do
     * this: it does not substitute in the bounds of a type variable, and a bound that refers to its
     * own type variable cannot be built before that type variable exists.
     *
     * @param freshTypeVariables fresh type variables, such as created by {@link
     *     #freshTypeVariable(TypeMirror, TypeMirror, ProcessingEnvironment)}, that are not used
     *     anywhere else yet; their bounds are side-effected
     * @param typeVariables the type variables to replace, at the same indices as {@code
     *     freshTypeVariables}
     * @param env processing environment
     */
    public static void substituteInBounds(
            List<? extends TypeMirror> freshTypeVariables,
            List<? extends TypeVariable> typeVariables,
            ProcessingEnvironment env) {
        for (TypeMirror fresh : freshTypeVariables) {
            if (!(fresh instanceof Type.TypeVar)) {
                throw new BugInCF("Not a type variable: %s [%s]", fresh, fresh.getClass());
            }
        }
        // Compute every new bound before setting any, so that each substitution sees the original
        // bounds. For a captured type variable, the wildcard field is not updated: javac only
        // compares it by identity, in isCaptureOf.
        List<TypeMirror> uppers = new ArrayList<>(freshTypeVariables.size());
        List<TypeMirror> lowers = new ArrayList<>(freshTypeVariables.size());
        for (TypeMirror fresh : freshTypeVariables) {
            Type.TypeVar typeVar = (Type.TypeVar) fresh;
            uppers.add(substitute(typeVar.getUpperBound(), typeVariables, freshTypeVariables, env));
            lowers.add(substitute(typeVar.getLowerBound(), typeVariables, freshTypeVariables, env));
        }
        for (int i = 0; i < freshTypeVariables.size(); i++) {
            Type.TypeVar typeVar = (Type.TypeVar) freshTypeVariables.get(i);
            try {
                if (TYPEVAR_SETUPPERBOUND != null) {
                    TYPEVAR_SETUPPERBOUND.invoke(typeVar, uppers.get(i));
                } else {
                    assert TYPEVAR_BOUND != null
                            : "@AssumeAssertion(nullness): set when TYPEVAR_SETUPPERBOUND is null";
                    @SuppressWarnings(
                            "interning:assignment") // Field.set requires an @Interned Object
                    @Interned Object upper = uppers.get(i);
                    TYPEVAR_BOUND.set(typeVar, upper);
                }
            } catch (IllegalAccessException | InvocationTargetException e) {
                throw new BugInCF("Cannot set the upper bound of " + typeVar, e);
            }
            typeVar.lower = (Type) lowers.get(i);
        }
    }

    /**
     * Returns the list of type variables such that a type variable in the list only references type
     * variables at a lower index than itself.
     *
     * @param collection a collection of type variables
     * @param types type utilities
     * @return the type variables ordered so that each type variable only references earlier type
     *     variables
     */
    public static List<TypeVariable> order(Collection<TypeVariable> collection, Types types) {
        List<TypeVariable> list = new ArrayList<>(collection);
        List<TypeVariable> ordered = new ArrayList<>(list.size());
        while (!list.isEmpty()) {
            TypeVariable free = doesNotContainOthers(list, types);
            list.remove(free);
            ordered.add(free);
        }
        return ordered;
    }

    /**
     * Returns the first TypeVariable in {@code collection} that does not contain any other type in
     * the collection.
     *
     * @param collection a collection of type variables
     * @param types types
     * @return the first TypeVariable in {@code collection} that does not contain any other type in
     *     the collection, but maybe itsself
     */
    // must be the same object from collection
    @SuppressWarnings({"interning:not.interned", "TypeEquals"})
    private static TypeVariable doesNotContainOthers(
            Collection<? extends TypeVariable> collection, Types types) {
        for (TypeVariable candidate : collection) {
            boolean doesNotContain = true;
            for (TypeVariable other : collection) {
                if (candidate != other && types.contains(candidate, other)) {
                    doesNotContain = false;
                    break;
                }
            }
            if (doesNotContain) {
                return candidate;
            }
        }
        throw new BugInCF("Not found: %s", StringsPlume.join(",", collection));
    }

    /**
     * This method returns the single abstract method declared by {@code functionalInterfaceType}.
     * (The type of this method is referred to as the function type.)
     *
     * @param functionalInterfaceType a functional interface type
     * @param env the processing environment
     * @return the single abstract method declared by the type
     */
    public static ExecutableElement findFunction(
            TypeMirror functionalInterfaceType, ProcessingEnvironment env) {
        Context ctx = ((JavacProcessingEnvironment) env).getContext();
        com.sun.tools.javac.code.Types javacTypes = com.sun.tools.javac.code.Types.instance(ctx);
        return (ExecutableElement)
                javacTypes.findDescriptorSymbol(((Type) functionalInterfaceType).asElement());
    }

    /**
     * This method returns the type of the single abstract method declared by {@code
     * functionalInterfaceType}.
     *
     * @param functionalInterfaceType functional interface
     * @param env ProcessingEnvironment
     * @return the single abstract method declared by the type of the tree
     */
    public static ExecutableType findFunctionType(
            TypeMirror functionalInterfaceType, ProcessingEnvironment env) {
        return (ExecutableType) findFunction(functionalInterfaceType, env).asType();
    }

    /**
     * Returns true if {@code type} or one of its enclosing types is raw. A member type of a raw
     * type, such as {@code Outer.Inner} for a generic class {@code Outer}, is raw (JLS 4.8), also
     * if it has no type parameters itself. An enclosing type that is a type variable is raw if its
     * upper bound, or the class bound of an intersection upper bound, or a superclass of that bound
     * up to the class that declares the member type, is raw or a member type of a raw type, whose
     * superclass is erased, too. A type variable is not raw itself, so this returns false if {@code
     * type} is a type variable.
     *
     * @param type the type to check
     * @return true if {@code type} or one of its enclosing types is raw
     */
    public static boolean isRawOrMemberOfRaw(TypeMirror type) {
        // Not javac's Type#isRaw: javac uses the type of the enclosing instance as the enclosing
        // type of an inner class instance creation, also if that is a type variable, and then
        // considers the created type raw. Here, the created type is raw only if the upper bound
        // of the type variable is.
        while (type.getKind() == TypeKind.DECLARED) {
            if (isRaw(type)) {
                return true;
            }
            Element declaringClass = ((DeclaredType) type).asElement().getEnclosingElement();
            type = ((DeclaredType) type).getEnclosingType();
            if (type.getKind() == TypeKind.TYPEVAR) {
                while (type.getKind() == TypeKind.TYPEVAR) {
                    type = ((TypeVariable) type).getUpperBound();
                }
                if (type.getKind() == TypeKind.INTERSECTION) {
                    // An inner class is a member of a class, and the class bound of an
                    // intersection comes first.
                    type = ((IntersectionType) type).getBounds().get(0);
                }
                // The bound can be a subclass of the class that declares the member type, as
                // `SubRaw` in `class SubRaw extends Outer`, so climb to that class.
                while (type.getKind() == TypeKind.DECLARED
                        && !((DeclaredType) type).asElement().equals(declaringClass)) {
                    // The supertypes of a member of a raw type are erased, too.
                    if (isRawOrMemberOfRaw(type)) {
                        return true;
                    }
                    type = ((TypeElement) ((DeclaredType) type).asElement()).getSuperclass();
                }
            }
        }
        return false;
    }

    /**
     * Returns true if {@code type} has type arguments. An intersection type has type arguments if
     * one of its bounds does, and a union type if the least upper bound of its alternatives does.
     *
     * @param type a type
     * @return true if {@code type} is a declared, intersection, or union type that has type
     *     arguments
     */
    public static boolean hasTypeArguments(TypeMirror type) {
        switch (type.getKind()) {
            case UNION:
                return hasTypeArguments(((Type.UnionClassType) type).getLub());
            case INTERSECTION:
                for (TypeMirror bound : ((IntersectionType) type).getBounds()) {
                    if (hasTypeArguments(bound)) {
                        return true;
                    }
                }
                return false;
            case DECLARED:
                return !((DeclaredType) type).getTypeArguments().isEmpty();
            default:
                return false;
        }
    }

    /**
     * Returns true if {@code type} is raw.
     *
     * @param type the type to check
     * @return true if {@code type} is raw
     */
    public static boolean isRaw(TypeMirror type) {
        if (type.getKind() != TypeKind.DECLARED) {
            return false;
        }
        TypeElement typeelem = (TypeElement) ((DeclaredType) type).asElement();
        DeclaredType declType = (DeclaredType) typeelem.asType();
        return !declType.getTypeArguments().isEmpty()
                && ((DeclaredType) type).getTypeArguments().isEmpty();
    }

    /**
     * Returns the most specific supertype of {@code type} that is an array, or null if {@code type}
     * is not a subtype of an array.
     *
     * @param type a type
     * @param types TypesUtils
     * @return the most specific supertype of {@code type} that is an array, or null if {@code type}
     *     is not a subtype of an array
     */
    public static @Nullable TypeMirror getMostSpecificArrayType(TypeMirror type, Types types) {
        if (type.getKind() == TypeKind.ARRAY) {
            return type;
        } else {
            for (TypeMirror superType : types.directSupertypes(type)) {
                TypeMirror arrayType = getMostSpecificArrayType(superType, types);
                if (arrayType != null) {
                    // Only one of the types can be an array type, so return the first one found.
                    return arrayType;
                }
            }
            return null;
        }
    }

    /**
     * Returns true if {@code type} is a parameterized type. A declared type is parameterized if it
     * has parameters. An array type is parameterized if the inner-most component type has
     * parameters.
     *
     * @param type type to check
     * @return true if {@code type} is a parameterized declared type or array type
     */
    public static boolean isParameterizedType(TypeMirror type) {
        return ((Type) type).isParameterized();
    }

    /**
     * Returns true if {@code typeMirror} is a declared type that has at least one wildcard as a
     * type argument.
     *
     * @param typeMirror type to check
     * @return true if {@code typeMirror} is a declared type that has at least one wildcard as a
     *     type argument
     */
    public static boolean isWildcardParameterized(TypeMirror typeMirror) {
        if (isParameterizedType(typeMirror) && typeMirror.getKind() == TypeKind.DECLARED) {
            for (TypeMirror t : ((DeclaredType) typeMirror).getTypeArguments()) {
                if (t.getKind() == TypeKind.WILDCARD) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Creates a wildcard with the given bounds. If {@code lowerBound} is non-null, the {@code
     * upperBound} must be {@code null} or {@code Object}. If {@code upperBound} is non-null and not
     * {@code Object}, then {@code lowerBound} must be {@code null};
     *
     * @param lowerBound the lower bound for the wildcard
     * @param upperBound the upper bound for the wildcard
     * @param types TypesUtils
     * @return a wildcard with the given bounds
     */
    public static TypeMirror createWildcard(
            TypeMirror lowerBound, TypeMirror upperBound, Types types) {
        TypeMirror nonObjectUpperBound = upperBound;
        if (isObject(upperBound)) {
            nonObjectUpperBound = null;
        }

        assert lowerBound == null || nonObjectUpperBound == null;
        WildcardType wildcardType = types.getWildcardType(nonObjectUpperBound, lowerBound);
        return com.sun.tools.javac.util.List.of((Type) wildcardType).head;
    }

    /**
     * Returns true if the type is byte, short, char, Byte, Short, or Character. All other
     * narrowings require a cast. See JLS 5.1.3.
     *
     * @param type a type
     * @param types the type utilities
     * @return true if assignment to the type may be a narrowing
     */
    public static boolean canBeNarrowingPrimitiveConversion(TypeMirror type, Types types) {
        // See CFGBuilder.CFGTranslationPhaseOne#conversionRequiresNarrowing()
        TypeMirror unboxedType = isBoxedPrimitive(type) ? types.unboxedType(type) : type;
        TypeKind unboxedKind = unboxedType.getKind();
        return unboxedKind == TypeKind.BYTE
                || unboxedKind == TypeKind.SHORT
                || unboxedKind == TypeKind.CHAR;
    }

    /**
     * Returns true if the two type variables are the same type variable. Meaning they have the same
     * name and the same enclosing element. Unlike {@link Types#isSameType(TypeMirror, TypeMirror)},
     * they do not have to be the same object.
     *
     * <p>This method is needed when a type has gone through type variable substitution, but only
     * some of the type variables were substituted. Also, a new {@link TypeVariable} object is
     * created as the type of a tree created by {@link
     * org.checkerframework.javacutil.trees.TreeBuilder}.
     *
     * @param typeVariable1 a type variable
     * @param typeVariable2 a type variable
     * @return if the two type variables are the same type variable
     */
    @EqualsMethod
    @SuppressWarnings("TypeEquals")
    public static boolean areSame(TypeVariable typeVariable1, TypeVariable typeVariable2) {
        if (typeVariable1 == typeVariable2) {
            return true;
        }
        Name otherName = typeVariable2.asElement().getSimpleName();
        Element otherEnclosingElement = typeVariable2.asElement().getEnclosingElement();

        return InternalUtils.sameName(typeVariable1.asElement().getSimpleName(), otherName)
                && otherEnclosingElement.equals(typeVariable1.asElement().getEnclosingElement());
    }
}
