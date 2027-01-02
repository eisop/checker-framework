package org.checkerframework.framework.util.typeinference8.types;

import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.Type.WildcardType;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.AnnotatedTypeParameterBounds;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;

/**
 * As explained in <a
 * href="https://docs.oracle.com/javase/specs/jls/se11/html/jls-18.html#jls-18.1">section 18.1</a>,
 * the JLS Chapter on type inference use the term "type" to "include type-like syntax that contains
 * inference variables". This class represents this types. Three subclasses of this class are:
 *
 * <ul>
 *   <li>{@link ProperType}: types that do not contain inference variables
 *   <li>{@link Variable}: inference variables
 *   <li>{@link InferenceType}: type-like syntax that contain at least one inference variable
 * </ul>
 */
public abstract class AbstractType {

    /** The kind of {@link AbstractType}. */
    public enum Kind {
        /** {@link ProperType}, a type that contains no inference variables. */
        PROPER,
        /** {@link UseOfVariable}, a use of an inference variable. */
        USE_OF_VARIABLE,
        /**
         * {@link InferenceType}, a type that contains inference variables, but is not an inference
         * variable.
         */
        INFERENCE_TYPE
    }

    /** The context object. */
    protected final Java8InferenceContext context;

    /** The {@link AnnotatedTypeFactory}. */
    protected final AnnotatedTypeFactory typeFactory;

    /** True if the annotations on this type should be ignored. */
    public final boolean ignoreAnnotations;

    /**
     * Creates an {@link AbstractType}.
     *
     * @param context the context object
     * @param ignoreAnnotations true if the annotations on this type should be ignored
     */
    protected AbstractType(Java8InferenceContext context, boolean ignoreAnnotations) {
        this.context = context;
        this.typeFactory = context.typeFactory;
        this.ignoreAnnotations = ignoreAnnotations;
    }

    /**
     * Returns the kind of {@link AbstractType}.
     *
     * @return the kind of {@link AbstractType}
     */
    public abstract Kind getKind();

    /**
     * Returns true if this type is a proper type.
     *
     * @return true if this type is a proper type
     */
    public boolean isProper() {
        return getKind() == Kind.PROPER;
    }

    /**
     * Returns true if this type is a use of an inference variable.
     *
     * @return true if this type is a use of an inference variable
     */
    public boolean isUseOfVariable() {
        return getKind() == Kind.USE_OF_VARIABLE;
    }

    /**
     * Returns true if this type contains inference variables, but is not an inference variable.
     *
     * @return true if this type contains inference variables, but is not an inference variable
     */
    public boolean isInferenceType() {
        return getKind() == Kind.INFERENCE_TYPE;
    }

    /**
     * Returns the TypeKind of the underlying Java type.
     *
     * @return the TypeKind of the underlying Java type
     */
    public final TypeKind getTypeKind() {
        return getJavaType().getKind();
    }

    /**
     * Creates a type using the given types.
     *
     * @param atm annotated type mirror
     * @param type type mirror
     * @param ignoreAnnotations true if the annotations on this type should be ignored
     * @return the new type
     */
    public abstract AbstractType create(
            AnnotatedTypeMirror atm, TypeMirror type, boolean ignoreAnnotations);

    /**
     * Returns the underlying Java type without inference variables.
     *
     * @return the underlying Java type without inference variables
     */
    public abstract TypeMirror getJavaType();

    /**
     * Returns the underlying Java type without inference variables.
     *
     * @return the underlying Java type without inference variables
     */
    public abstract AnnotatedTypeMirror getAnnotatedType();

    /**
     * Return a set of all inference variables referenced by this type.
     *
     * <p>The returned set might be mutable or immutable, and it might or might not be freshly
     * allocated. Callers that need to mutate the result must copy it first.
     *
     * @return a set of all inference variables referenced by this type
     */
    public abstract Set<Variable> getInferenceVariables();

    /**
     * Returns a new type that is the same as this one except the variables in {@code
     * instantiations} have been replaced by their instantiation.
     *
     * @return a new type that is the same as this one except the variables in {@code
     *     instantiations} have been replaced by their instantiation
     */
    public abstract AbstractType applyInstantiations();

    /**
     * Returns true if this type is java.lang.Object.
     *
     * @return true if this type is java.lang.Object
     */
    public abstract boolean isObject();

    /**
     * Assuming the type is a declared type, this method returns the upper bounds of its type
     * parameters. (A type parameter of a declared type, can't refer to any type being inferred, so
     * they are proper types.)
     *
     * @return the upper bounds of the type parameter of this type
     */
    public List<ProperType> getTypeParameterBounds() {
        TypeElement typeelem = (TypeElement) ((DeclaredType) getJavaType()).asElement();
        List<ProperType> bounds = new ArrayList<>();
        List<AnnotatedTypeParameterBounds> typeVars =
                typeFactory.typeVariablesFromUse(
                        (AnnotatedDeclaredType) getAnnotatedType(), typeelem);
        Iterator<? extends TypeParameterElement> javaEle = typeelem.getTypeParameters().iterator();

        for (AnnotatedTypeParameterBounds bound : typeVars) {
            TypeVariable typeVariable = (TypeVariable) javaEle.next().asType();
            bounds.add(
                    new ProperType(
                            bound.getUpperBound(),
                            typeVariable.getUpperBound(),
                            context,
                            ignoreAnnotations));
        }
        return bounds;
    }

    /**
     * If this type is a captured type variable, returns the capture of its upper bound. Otherwise,
     * returns this type.
     *
     * <p>javac uses this type for an argument whose type is a captured type variable, see {@code
     * com.sun.tools.javac.comp.Resolve.MethodResultInfo#check}.
     *
     * @param context the context object
     * @return the capture of the upper bound of this type if this type is a captured type variable,
     *     and this type otherwise
     */
    public AbstractType capturedTypeVarUpperBound(Java8InferenceContext context) {
        AbstractType result = this;
        while (TypesUtils.isCapturedTypeVariable(result.getJavaType())) {
            result = result.getTypeVarUpperBound().capture(context);
        }
        return result;
    }

    /**
     * Returns a new type that is the capture of this type.
     *
     * @param context the context object
     * @return a new type that is the capture of this type
     */
    public AbstractType capture(Java8InferenceContext context) {
        AnnotatedTypeMirror capturedType =
                context.typeFactory.applyCaptureConversion(getAnnotatedType());
        return create(capturedType, capturedType.getUnderlyingType(), ignoreAnnotations);
    }

    /**
     * Returns a new type that is the capture of this type and of its enclosing types, as javac's
     * {@code Types#capture} computes it. For example, the capture of {@code Outer<? extends
     * String>.Inner} is {@code Outer<CAP#1>.Inner}. {@link #capture} captures only the type
     * arguments of this type itself.
     *
     * @param context the context object
     * @return a new type that is the capture of this type and of its enclosing types
     */
    public AbstractType captureWithEnclosingTypes(Java8InferenceContext context) {
        if (getJavaType().getKind() != TypeKind.DECLARED
                || getAnnotatedType().getKind() != TypeKind.DECLARED) {
            return capture(context);
        }
        AnnotatedDeclaredType captured =
                captureWithEnclosingTypes((AnnotatedDeclaredType) getAnnotatedType(), context);
        return create(captured, captured.getUnderlyingType(), ignoreAnnotations);
    }

    /**
     * Returns the capture of {@code type} and of its enclosing types, as javac's {@code
     * Types#capture} computes it. For example, the capture of {@code Outer<? extends String>.Inner}
     * is {@code Outer<CAP#1>.Inner}.
     *
     * @param type an annotated declared type
     * @param context the context object
     * @return the capture of {@code type} and of its enclosing types
     */
    static AnnotatedDeclaredType captureWithEnclosingTypes(
            AnnotatedDeclaredType type, Java8InferenceContext context) {
        DeclaredType capturedJava =
                (DeclaredType) context.types.capture((Type) type.getUnderlyingType());
        AnnotatedDeclaredType captured =
                (AnnotatedDeclaredType)
                        context.typeFactory.applyCaptureConversion(type, capturedJava);
        return captureEnclosingTypes(captured, capturedJava, context.typeFactory);
    }

    /**
     * Returns {@code type} with each of its enclosing types replaced by the capture of that
     * enclosing type in {@code capturedJava}.
     *
     * @param type an annotated declared type
     * @param capturedJava the capture of the underlying type of {@code type}
     * @param typeFactory the type factory
     * @return {@code type}, or a copy of it with captured enclosing types
     */
    // The identity comparison detects that applyCaptureConversion returned its argument, because
    // there was nothing to capture.
    @SuppressWarnings("interning:not.interned")
    private static AnnotatedDeclaredType captureEnclosingTypes(
            AnnotatedDeclaredType type,
            DeclaredType capturedJava,
            AnnotatedTypeFactory typeFactory) {
        AnnotatedDeclaredType enclosing = type.getEnclosingType();
        TypeMirror capturedEnclosingJava = capturedJava.getEnclosingType();
        if (enclosing == null
                || capturedEnclosingJava.getKind() != TypeKind.DECLARED
                // The enclosing type of an anonymous class is the type of the outer instance of
                // its superclass, as for o.new Inner() {}, but javac's enclosing type is the class
                // that lexically encloses it. Only corresponding enclosing types are captured.
                || !enclosing
                        .getUnderlyingType()
                        .asElement()
                        .equals(((DeclaredType) capturedEnclosingJava).asElement())) {
            return type;
        }
        AnnotatedDeclaredType capturedEnclosing =
                (AnnotatedDeclaredType)
                        typeFactory.applyCaptureConversion(enclosing, capturedEnclosingJava);
        capturedEnclosing =
                captureEnclosingTypes(
                        capturedEnclosing, (DeclaredType) capturedEnclosingJava, typeFactory);
        if (capturedEnclosing == enclosing) {
            return type;
        }
        AnnotatedDeclaredType result = type.shallowCopy();
        result.setEnclosingType(capturedEnclosing);
        return result;
    }

    /**
     * If {@code superType} is a super type of this type, then this method returns the super type of
     * this type that is the same class as {@code superType}. Otherwise, it returns null
     *
     * @param superType a type, need not be a super type of this type
     * @return super type of this type that is the same class as {@code superType} or null if one
     *     doesn't exist
     */
    public AbstractType asSuper(TypeMirror superType) {
        TypeMirror typeJava = getJavaType();
        if (typeJava.getKind() == TypeKind.WILDCARD) {
            typeJava = ((WildcardType) typeJava).getExtendsBound();
        }
        TypeMirror asSuperJava =
                context.types.asSuper((Type) typeJava, ((Type) superType).asElement());
        if (asSuperJava == null) {
            return null;
        }

        AnnotatedTypeMirror type = getAnnotatedType();

        if (type.getKind() == TypeKind.WILDCARD) {
            type = ((AnnotatedWildcardType) type).getExtendsBound();
        }

        AnnotatedTypeMirror superAnnotatedType =
                AnnotatedTypeMirror.createType(superType, typeFactory, type.isDeclaration());
        typeFactory.initializeAtm(superAnnotatedType);
        AnnotatedTypeMirror asSuper = AnnotatedTypes.asSuper(typeFactory, type, superAnnotatedType);
        return create(asSuper, asSuper.getUnderlyingType(), ignoreAnnotations);
    }

    /**
     * If this {@link AbstractType} is a functional interface type, then {@code functionType} is its
     * function type. Otherwise, {@code functionType} is null. Initialized by {@link
     * #getFunctionType()}.
     */
    private Pair<AnnotatedExecutableType, ExecutableType> functionType = null;

    /**
     * If this {@link AbstractType} is a functional interface type, then its function type is
     * returned. Otherwise, returns null.
     *
     * @return this {@link AbstractType} is a functional interface type, then its function type is
     *     returned; otherwise, returns null
     */
    Pair<AnnotatedExecutableType, ExecutableType> getFunctionType() {
        if (functionType == null) {
            ExecutableElement element = TypesUtils.findFunction(getJavaType(), context.env);
            AnnotatedDeclaredType groundType =
                    makeGround((AnnotatedDeclaredType) getAnnotatedType(), typeFactory);
            AnnotatedExecutableType aet =
                    AnnotatedTypes.asMemberOf(context.modelTypes, typeFactory, groundType, element);
            functionType = Pair.of(aet, aet.getUnderlyingType());
        }
        return functionType;
    }

    /**
     * If this type is a functional interface whose function type returns a value, then this method
     * returns that return type. Otherwise, returns null: null is returned both when this type is
     * not a functional interface and when its function type's result is void. A void result is
     * signaled by null rather than by a type of kind {@link TypeKind#VOID} because an AbstractType
     * never represents void, an invariant that {@link ProperType} asserts. The returned type is
     * therefore never of kind {@link TypeKind#VOID}.
     *
     * @return the return type of the function type of this type, or null if this type is not a
     *     functional interface or its function type's result is void
     */
    public @Nullable AbstractType getFunctionTypeReturnType() {
        if (TypesUtils.isFunctionalInterface(getJavaType(), context.env)) {
            Pair<AnnotatedExecutableType, ExecutableType> pair = getFunctionType();
            ExecutableType elementType = pair.second;
            TypeMirror returnTypeJava = elementType.getReturnType();
            if (returnTypeJava.getKind() == TypeKind.VOID) {
                return null;
            }

            AnnotatedExecutableType aet = pair.first;
            AnnotatedTypeMirror returnType = aet.getReturnType();
            if (returnType.getKind() == TypeKind.VOID) {
                return null;
            }
            return create(returnType, returnTypeJava, ignoreAnnotations);
        } else {
            return null;
        }
    }

    /**
     * If this type is a functional interface, then this method returns the parameter types of the
     * function type of that functional interface. Otherwise, it returns null.
     *
     * @return the parameter types of the function type of this type or null if no function type
     *     exists
     */
    public List<AbstractType> getFunctionTypeParameterTypes() {
        if (TypesUtils.isFunctionalInterface(getJavaType(), context.env)) {
            Pair<AnnotatedExecutableType, ExecutableType> pair = getFunctionType();
            List<? extends TypeMirror> paramsTypeMirror = pair.second.getParameterTypes();
            List<AbstractType> params = new ArrayList<>();
            Iterator<? extends TypeMirror> iter = paramsTypeMirror.iterator();
            for (AnnotatedTypeMirror param : pair.first.getParameterTypes()) {
                params.add(create(param, iter.next(), ignoreAnnotations));
            }
            return params;
        } else {
            return null;
        }
    }

    /**
     * Returns the non-wildcard parameterization of {@code type}, as defined in <a
     * href="https://docs.oracle.com/javase/specs/jls/se21/html/jls-9.html#jls-9.9">JLS 9.9</a>.
     * This is the ground target type of a lambda expression or a method reference whose target type
     * is a wildcard-parameterized functional interface type (<a
     * href="https://docs.oracle.com/javase/specs/jls/se21/html/jls-15.html#jls-15.27.3">JLS
     * 15.27.3</a>, <a
     * href="https://docs.oracle.com/javase/specs/jls/se21/html/jls-15.html#jls-15.13.2">JLS
     * 15.13.2</a>).
     *
     * <p>Each wildcard type argument {@code Ai} of {@code type}, whose corresponding type parameter
     * {@code Pi} has declared bound {@code Bi}, is replaced as follows:
     *
     * <ul>
     *   <li>If {@code Bi} mentions a type parameter of the generic class of {@code type}, including
     *       {@code Pi} itself (as in the F-bounded {@code interface I<T extends Comparable<T>>}),
     *       then JLS 9.9 leaves the non-wildcard parameterization undefined. This method then does
     *       what javac does in {@code com.sun.tools.javac.code.Types#removeWildcards}: it uses the
     *       bound of the wildcard, that is, its extends bound for {@code ?} and {@code ? extends
     *       Ui} and its super bound for {@code ? super Li}. The declared bound {@code Bi} cannot be
     *       used here, because it mentions type parameters of the generic class that are not in
     *       scope at the use.
     *   <li>Otherwise, {@code ?} and {@code ? extends Ui} are replaced by {@code glb(Bi, Ui)} and
     *       {@code ? super Li} by {@code Li}. The arguments of the glb are in the same order as in
     *       javac, which matters because javac's glb is not symmetric; see {@link
     *       AnnotatedTypes#annotatedGLB}.
     * </ul>
     *
     * <p>The type arguments of a raw type are always handled by the second case. (javac does not
     * compute a non-wildcard parameterization of a raw type at all.)
     *
     * <p>The type arguments of the enclosing types of {@code type} are handled in the same way, so
     * that the result for {@code Outer<String>.Inner} is {@code Outer<String>.Inner} rather than
     * {@code Outer<T>.Inner}. For a member class inherited from a superclass, as {@code
     * Sub<String>.Inner}, the enclosing type is first viewed as that superclass. The enclosing
     * types of an anonymous class are not used.
     *
     * @param type a type to ground
     * @param typeFactory type factory
     * @return the non-wildcard parameterization of {@code type}
     */
    static AnnotatedDeclaredType makeGround(
            AnnotatedDeclaredType type, AnnotatedTypeFactory typeFactory) {
        Element e = type.getUnderlyingType().asElement();
        AnnotatedDeclaredType decl = typeFactory.getAnnotatedType((TypeElement) e);
        Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArg = new HashMap<>();
        // The type arguments of the enclosing types are substituted, too: a member of an inner
        // class can use the type parameters of the enclosing classes.
        AnnotatedDeclaredType enclosingDecl = decl;
        for (AnnotatedDeclaredType enclosing = type;
                enclosing != null && enclosingDecl != null;
                enclosing = enclosing.getEnclosingType(),
                        enclosingDecl = enclosingDecl.getEnclosingType()) {
            if (!enclosing
                    .getUnderlyingType()
                    .asElement()
                    .equals(enclosingDecl.getUnderlyingType().asElement())) {
                // An inherited member class, as in Sub<String>.Inner for an Inner declared in a
                // superclass of Sub: use the type arguments of that superclass.
                enclosing = AnnotatedTypes.castedAsSuper(typeFactory, enclosing, enclosingDecl);
            }
            addGroundTypeArguments(enclosing, enclosingDecl, typeFactory, typeVarToTypeArg);
            if (((TypeElement) enclosingDecl.getUnderlyingType().asElement()).getNestingKind()
                    == NestingKind.ANONYMOUS) {
                // The enclosing type of an anonymous class is the type of the outer instance of its
                // superclass, as for o.new Inner() {}, not of the class that lexically encloses it.
                break;
            }
        }
        return (AnnotatedDeclaredType)
                typeFactory.getTypeVarSubstitutor().substitute(typeVarToTypeArg, decl.asUse());
    }

    /**
     * Adds a mapping from each type parameter of {@code decl} to the corresponding type argument of
     * {@code type} to {@code typeVarToTypeArg}. A wildcard type argument is replaced by a type that
     * is not a wildcard, as specified in JLS 9.9.
     *
     * @param type a declared type; its enclosing types are not considered
     * @param decl the type of the declaration of the class of {@code type}
     * @param typeFactory type factory
     * @param typeVarToTypeArg the map to add to
     */
    private static void addGroundTypeArguments(
            AnnotatedDeclaredType type,
            AnnotatedDeclaredType decl,
            AnnotatedTypeFactory typeFactory,
            Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArg) {
        Iterator<AnnotatedTypeMirror> bounds = decl.getTypeArguments().iterator();
        com.sun.tools.javac.util.List<Type> typeParameters =
                ((Type) decl.getUnderlyingType()).getTypeArguments();

        for (AnnotatedTypeMirror pn : type.getTypeArguments()) {
            AnnotatedTypeVariable typeVariable = (AnnotatedTypeVariable) bounds.next();
            if (pn.getKind() != TypeKind.WILDCARD) {
                typeVarToTypeArg.put(typeVariable.getUnderlyingType(), pn);
                continue;
            }
            AnnotatedWildcardType wildcardType = (AnnotatedWildcardType) pn;
            boolean isSuperWildcard = wildcardType.getSuperBound().getKind() != TypeKind.NULL;
            AnnotatedTypeMirror typeArg;
            if (isSuperWildcard) {
                typeArg = wildcardType.getSuperBound();
            } else if (!wildcardType.isTypeArgOfRawType()
                    && ((Type) typeVariable.getUnderlyingType().getUpperBound())
                            .containsAny(typeParameters)) {
                typeArg = wildcardType.getExtendsBound();
            } else {
                typeArg =
                        AnnotatedTypes.annotatedGLB(
                                typeFactory,
                                typeVariable.getUpperBound(),
                                wildcardType.getExtendsBound());
            }
            typeVarToTypeArg.put(typeVariable.getUnderlyingType(), typeArg);
        }
    }

    /**
     * Returns true if the type is a raw type.
     *
     * @return true if the type is a raw type
     */
    public boolean isRaw() {
        if (getAnnotatedType().getKind() == TypeKind.DECLARED) {
            return ((AnnotatedDeclaredType) getAnnotatedType()).isUnderlyingTypeRaw();
        }
        return false;
    }

    /**
     * Returns a new type that is the same type as this one, but whose type arguments are {@code
     * args}.
     *
     * @param args a list of type arguments
     * @return a new type that is the same type as this one, but whose type arguments are {@code
     *     args}
     */
    public AbstractType replaceTypeArgs(List<AbstractType> args) {
        DeclaredType declaredType = (DeclaredType) getJavaType();
        int n = args.size();
        TypeMirror[] newArgs = new TypeMirror[n];
        List<AnnotatedTypeMirror> argTypes = new ArrayList<>(n);
        int i = 0;
        for (AbstractType t : args) {
            newArgs[i++] = t.getJavaType();
            argTypes.add(t.getAnnotatedType());
        }
        TypeMirror newTypeJava =
                context.env
                        .getTypeUtils()
                        .getDeclaredType((TypeElement) declaredType.asElement(), newArgs);

        AnnotatedDeclaredType newType =
                (AnnotatedDeclaredType)
                        AnnotatedTypeMirror.createType(
                                newTypeJava, typeFactory, getAnnotatedType().isDeclaration());
        newType.setTypeArguments(argTypes);
        newType.replaceAnnotations(getAnnotatedType().getAnnotations());
        return create(newType, newTypeJava, ignoreAnnotations);
    }

    /**
     * Returns true if the proper type is a parameterized class or interface type, or an inner class
     * type of a parameterized class or interface type (directly or indirectly)
     *
     * @return true if T is a parameterized type
     */
    public boolean isParameterizedType() {
        // TODO this isn't matching the JavaDoc.
        return ((Type) getJavaType()).isParameterized() || ((Type) getJavaType()).isRaw();
    }

    /**
     * Returns the most specific array type that is a super type of this type or null if one doesn't
     * exist.
     *
     * @return the most specific array type that is a super type of this type or null if one doesn't
     *     exist
     */
    public AbstractType getMostSpecificArrayType() {
        if (getTypeKind() == TypeKind.ARRAY) {
            return this;
        } else if (TypesUtils.isObject(getJavaType())) {
            return null;
        } else {
            AnnotatedTypeMirror msat = mostSpecificArrayType(getAnnotatedType());
            TypeMirror typeMirror =
                    TypesUtils.getMostSpecificArrayType(getJavaType(), context.modelTypes);
            if (msat != null) {
                return create(msat, typeMirror, ignoreAnnotations);
            }
            return null;
        }
    }

    /**
     * Returns the most specific array type, that is the first super type of {@code type} that is
     * not an array.
     *
     * @param type annotated type mirror
     * @return the first supertype of {@code type} that is an array
     */
    private static AnnotatedTypeMirror mostSpecificArrayType(AnnotatedTypeMirror type) {
        if (type.getKind() == TypeKind.ARRAY) {
            return type;
        } else if (TypesUtils.isObject(type.getUnderlyingType())) {
            return null;
        } else {
            for (AnnotatedTypeMirror superType : type.directSupertypes()) {
                AnnotatedTypeMirror arrayType = mostSpecificArrayType(superType);
                if (arrayType != null) {
                    return arrayType;
                }
            }
            return null;
        }
    }

    /**
     * Returns true if this type is a primitive array.
     *
     * @return true if this type is a primitive array
     */
    public boolean isPrimitiveArray() {
        return getJavaType().getKind() == TypeKind.ARRAY
                && ((ArrayType) getJavaType()).getComponentType().getKind().isPrimitive();
    }

    /**
     * Returns assuming type is an intersection type, this method returns the bounds in this type.
     *
     * @return assuming type is an intersection type, this method returns the bounds in this type
     */
    public List<AbstractType> getIntersectionBounds() {
        List<? extends TypeMirror> boundsJava = ((IntersectionType) getJavaType()).getBounds();
        Iterator<? extends TypeMirror> iter = boundsJava.iterator();
        List<AbstractType> bounds = new ArrayList<>();
        for (AnnotatedTypeMirror bound :
                ((AnnotatedIntersectionType) getAnnotatedType()).directSupertypes()) {
            bounds.add(create(bound, iter.next(), ignoreAnnotations));
        }
        return bounds;
    }

    /**
     * Returns assuming this type is a type variable, this method returns the upper bound of this
     * type.
     *
     * @return assuming this type is a type variable, this method returns the upper bound of this
     *     type
     */
    public AbstractType getTypeVarUpperBound() {
        TypeMirror javaUpperBound = ((TypeVariable) getJavaType()).getUpperBound();
        return create(
                ((AnnotatedTypeVariable) getAnnotatedType()).getUpperBound(),
                javaUpperBound,
                ignoreAnnotations);
    }

    /**
     * Returns assuming this type is a type variable that has a lower bound, this method returns the
     * lower bound of this type.
     *
     * @return assuming this type is a type variable that has a lower bound, this method returns the
     *     lower bound of this type
     */
    public AbstractType getTypeVarLowerBound() {
        TypeMirror lowerBound = ((TypeVariable) getJavaType()).getLowerBound();
        return create(
                ((AnnotatedTypeVariable) getAnnotatedType()).getLowerBound(),
                lowerBound,
                ignoreAnnotations);
    }

    /**
     * Returns true if this type is a type variable with a lower bound.
     *
     * @return true if this type is a type variable with a lower bound
     */
    public boolean isLowerBoundTypeVariable() {
        return ((TypeVariable) getJavaType()).getLowerBound().getKind() != TypeKind.NULL;
    }

    /**
     * Returns true if this type is a parameterized type whose has at least one wildcard as a type
     * argument.
     *
     * @return true if this type is a parameterized type whose has at least one wildcard as a type
     *     argument
     */
    public boolean isWildcardParameterizedType() {
        return TypesUtils.isWildcardParameterized(getJavaType());
    }

    /**
     * Returns this type's type arguments or null if this type isn't a declared type.
     *
     * @return this type's type arguments or null this type isn't a declared type
     */
    public List<AbstractType> getTypeArguments() {
        if (getJavaType().getKind() != TypeKind.DECLARED) {
            return null;
        }
        if (((AnnotatedDeclaredType) getAnnotatedType()).isUnderlyingTypeRaw()) {
            return Collections.emptyList();
        }
        List<? extends TypeMirror> javaTypeArgs = ((DeclaredType) getJavaType()).getTypeArguments();
        Iterator<? extends TypeMirror> iter = javaTypeArgs.iterator();
        List<AbstractType> list = new ArrayList<>();
        for (AnnotatedTypeMirror typeArg :
                ((AnnotatedDeclaredType) getAnnotatedType()).getTypeArguments()) {
            list.add(create(typeArg, iter.next(), ignoreAnnotations));
        }
        return list;
    }

    /**
     * Returns the enclosing type of this type if this type is an inner class type of a
     * parameterized type, directly or indirectly; otherwise, returns null. The type arguments of
     * the enclosing type are type arguments of this type, too (JLS 4.5).
     *
     * <p>The returned type ignores annotations if this type does. Otherwise, constraints on it add
     * qualifier bounds, too, just like the type hierarchy, which compares the type arguments of the
     * enclosing types of two declared types (see {@link
     * org.checkerframework.framework.type.DefaultTypeHierarchy#visitTypeArgs}).
     *
     * @return the parameterized enclosing type of this type, or null if there is none
     */
    public @Nullable AbstractType getParameterizedEnclosingType() {
        if (getJavaType().getKind() != TypeKind.DECLARED) {
            return null;
        }
        TypeMirror javaEnclosing = ((DeclaredType) getJavaType()).getEnclosingType();
        AnnotatedDeclaredType enclosing =
                ((AnnotatedDeclaredType) getAnnotatedType()).getEnclosingType();
        if (enclosing == null
                || javaEnclosing.getKind() != TypeKind.DECLARED
                || !((Type) javaEnclosing).isParameterized()) {
            return null;
        }
        return create(enclosing, javaEnclosing, ignoreAnnotations);
    }

    /**
     * Returns true if the type is an unbound wildcard.
     *
     * @return true if the type is an unbound wildcard
     */
    public boolean isUnboundWildcard() {
        return TypesUtils.hasNoExplicitBound(getJavaType());
    }

    /**
     * Returns true if the type is a wildcard with an upper bound.
     *
     * @return true if the type is a wildcard with an upper bound
     */
    public boolean isUpperBoundedWildcard() {
        return TypesUtils.hasExplicitExtendsBound(getJavaType());
    }

    /**
     * Returns true if the type is a wildcard with a lower bound.
     *
     * @return true if the type is a wildcard with a lower bound
     */
    public boolean isLowerBoundedWildcard() {
        return TypesUtils.hasExplicitSuperBound(getJavaType());
    }

    /**
     * Returns if this type is a wildcard return its lower bound; otherwise, return null.
     *
     * @return if this type is a wildcard return its lower bound; otherwise, return null
     */
    public AbstractType getWildcardLowerBound() {
        if (getJavaType().getKind() == TypeKind.WILDCARD) {
            WildcardType wild = (WildcardType) getJavaType();
            return create(
                    ((AnnotatedWildcardType) getAnnotatedType()).getSuperBound(),
                    wild.getSuperBound(),
                    ignoreAnnotations);
        }
        return null;
    }

    /**
     * Returns if this type is a wildcard return its upper bound; otherwise, return null.
     *
     * @return if this type is a wildcard return its upper bound; otherwise, return null
     */
    public AbstractType getWildcardUpperBound() {
        if (getJavaType().getKind() == TypeKind.WILDCARD) {
            TypeMirror upperBoundJava = ((WildcardType) getJavaType()).getExtendsBound();
            if (upperBoundJava == null) {
                upperBoundJava = context.object.getJavaType();
            }
            return create(
                    ((AnnotatedWildcardType) getAnnotatedType()).getExtendsBound(),
                    upperBoundJava,
                    ignoreAnnotations);
        } else {
            return null;
        }
    }

    /**
     * Returns new type whose Java type is the erasure of this type.
     *
     * @return a new type whose Java type is the erasure of this type
     */
    public AbstractType getErased() {
        TypeMirror typeMirror = context.env.getTypeUtils().erasure(getJavaType());
        return create(getAnnotatedType().getErased(), typeMirror, ignoreAnnotations);
    }

    /**
     * Returns the array component type fo this type or null if on does not exist.
     *
     * @return the array component type of this type or null if one does not exist
     */
    public final AbstractType getComponentType() {
        if (getJavaType().getKind() == TypeKind.ARRAY) {
            TypeMirror javaType = ((ArrayType) getJavaType()).getComponentType();
            return create(
                    ((AnnotatedArrayType) getAnnotatedType()).getComponentType(),
                    javaType,
                    ignoreAnnotations);
        } else {
            return null;
        }
    }

    /**
     * Returns the primary qualifiers on this type.
     *
     * @return the primary qualifiers on this type
     */
    public abstract Set<AbstractQualifier> getQualifiers();

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        AbstractType that = (AbstractType) o;
        if (ignoreAnnotations != that.ignoreAnnotations) {
            return false;
        }

        if (!context.equals(that.context)) {
            return false;
        }
        return typeFactory.equals(that.typeFactory);
    }

    @Override
    public int hashCode() {
        int result = context.hashCode();
        result = 31 * result + typeFactory.hashCode();
        return result;
    }
}
