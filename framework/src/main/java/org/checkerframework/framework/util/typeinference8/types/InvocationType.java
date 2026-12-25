package org.checkerframework.framework.util.typeinference8.types;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberReferenceTree.ReferenceMode;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.TypeTag;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.SyntheticArrays;
import org.checkerframework.framework.type.visitor.SimpleAnnotatedTypeScanner;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.framework.util.typeinference8.util.Theta;
import org.checkerframework.javacutil.AnnotationMirrorMap;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;

/** A method type for an invocation of a method or constructor. */
public class InvocationType {

    /** A method or constructor invocation. */
    private final ExpressionTree invocation;

    /** The annotated method type. */
    private final AnnotatedExecutableType annotatedExecutableType;

    /** The Java method type. */
    private final ExecutableType methodType;

    /**
     * For an unbound method reference, the type that the first parameter of its function type must
     * be a subtype of: the reference type before {@code ::}, with the primary qualifiers of its
     * non-wildcard parameterization; otherwise null.
     */
    private final @Nullable AnnotatedTypeMirror unboundReceiverType;

    /** The context. */
    private final Java8InferenceContext context;

    /** The annotated type factory. */
    private final AnnotatedTypeFactory typeFactory;

    /** A mapping from polymorphic annotation to {@link QualifierVar}. */
    private final AnnotationMirrorMap<QualifierVar> qualifierVars;

    /**
     * Creates an invocation type.
     *
     * @param annotatedExecutableType annotated method type
     * @param methodType java method type
     * @param invocation a method or constructor invocation
     * @param context the context
     */
    public InvocationType(
            AnnotatedExecutableType annotatedExecutableType,
            ExecutableType methodType,
            ExpressionTree invocation,
            Java8InferenceContext context) {
        this(annotatedExecutableType, methodType, null, invocation, context);
    }

    /**
     * Creates an invocation type.
     *
     * @param annotatedExecutableType annotated method type
     * @param methodType java method type
     * @param unboundReceiverType if {@code invocation} is an unbound method reference, the type
     *     that the first parameter of its function type must be a subtype of; otherwise null
     * @param invocation a method or constructor invocation
     * @param context the context
     */
    /*package-private*/ InvocationType(
            AnnotatedExecutableType annotatedExecutableType,
            ExecutableType methodType,
            @Nullable AnnotatedTypeMirror unboundReceiverType,
            ExpressionTree invocation,
            Java8InferenceContext context) {
        assert annotatedExecutableType != null && methodType != null;
        this.annotatedExecutableType = annotatedExecutableType;
        this.methodType = methodType;
        this.unboundReceiverType = unboundReceiverType;
        this.invocation = invocation;
        this.context = context;
        this.typeFactory = context.typeFactory;

        SimpleAnnotatedTypeScanner<Void, Set<AnnotationMirror>> s =
                new SimpleAnnotatedTypeScanner<>((type, polys) -> {
                    for (AnnotationMirror a : type.getAnnotations()) {
                        if (typeFactory.getQualifierHierarchy().isPolymorphicQualifier(a)) {
                            polys.add(a);
                        }
                    }
                    return null;
                });
        Set<AnnotationMirror> polys = new AnnotationMirrorSet();
        s.visit(annotatedExecutableType, polys);
        AnnotationMirrorMap<QualifierVar> qualifierVars = new AnnotationMirrorMap<>();
        for (AnnotationMirror poly : polys) {
            qualifierVars.put(poly, new QualifierVar(invocation, poly, context));
        }
        this.qualifierVars = qualifierVars;
    }

    /**
     * Returns the method or constructor invocation.
     *
     * @return the method or constructor invocation
     */
    public ExpressionTree getInvocation() {
        return invocation;
    }

    /**
     * Returns the java method type.
     *
     * @return the java method type
     */
    public ExecutableType getJavaType() {
        return annotatedExecutableType.getUnderlyingType();
    }

    /**
     * Returns the thrown types.
     *
     * @param map a mapping from type variable to inference variable
     * @return the thrown types
     */
    public List<? extends AbstractType> getThrownTypes(Theta map) {
        List<AbstractType> thrown = new ArrayList<>();
        Iterator<? extends TypeMirror> iter = methodType.getThrownTypes().iterator();
        for (AnnotatedTypeMirror t : annotatedExecutableType.getThrownTypes()) {
            thrown.add(InferenceType.create(t, iter.next(), map, context));
        }
        return thrown;
    }

    /**
     * Returns the return type.
     *
     * @param map a mapping from type variable to inference variable
     * @return the return type
     */
    public AbstractType getReturnType(Theta map) {
        TypeMirror returnTypeJava;
        AnnotatedTypeMirror returnType;

        if (TreeUtils.isDiamondTree(invocation)) {
            NewClassTree newClassTree = (NewClassTree) invocation;
            // For an anonymous class, `new C<>(args) {...}`, the type arguments of its superclass
            // C are inferred as for `new C<>(args)` (JLS 15.9.3).
            Tree classTypeTree =
                    newClassTree.getClassBody() == null
                            ? newClassTree
                            : newClassTree.getIdentifier();
            Type classTypeJava = (Type) TreeUtils.typeOf(classTypeTree);
            Element e = classTypeJava.asElement();
            returnTypeJava = e.asType();
            returnType = typeFactory.getAnnotatedType(e);
            // The type arguments of the class are inferred, but those of an enclosing type are
            // the type arguments of the type of the enclosing instance.
            AnnotatedDeclaredType declaredEnclosing =
                    ((AnnotatedDeclaredType) returnType).getEnclosingType();
            // For `t.new C<>()`, the enclosing type can be a type variable or an intersection type.
            Type javaEnclosing =
                    (Type)
                            TypesUtils.enclosingTypeAsDeclaringClass(
                                    classTypeJava.getEnclosingType(), (TypeElement) e, context.env);
            AnnotatedTypeMirror receiver = typeFactory.getReceiverType(invocation);
            if (newClassTree.getClassBody() != null
                    && newClassTree.getEnclosingExpression() == null
                    && javaEnclosing.hasTag(TypeTag.CLASS)
                    && receiver instanceof AnnotatedDeclaredType) {
                // The implicit receiver is the enclosing instance of the anonymous class.  That of
                // C is the innermost enclosing instance of a subclass of C's enclosing class.
                receiver =
                        AnnotatedTypes.innermostEnclosingSubtype(
                                (AnnotatedDeclaredType) receiver, javaEnclosing, typeFactory.types);
            }
            if (declaredEnclosing != null
                    && receiver != null
                    && javaEnclosing.hasTag(TypeTag.CLASS)) {
                Type classType = (Type) returnTypeJava;
                returnTypeJava =
                        new Type.ClassType(
                                javaEnclosing, classType.getTypeArguments(), classType.tsym);
                returnType = returnType.deepCopy();
                ((AnnotatedDeclaredType) returnType)
                        .setEnclosingType(
                                AnnotatedTypes.asSuper(typeFactory, receiver, declaredEnclosing));
            }
        } else if (invocation instanceof MethodInvocationTree
                || invocation instanceof MemberReferenceTree) {
            if (invocation instanceof MemberReferenceTree
                    && ((MemberReferenceTree) invocation).getMode() == ReferenceMode.NEW) {
                returnType =
                        context.typeFactory.getResultingTypeOfConstructorMemberReference(
                                (MemberReferenceTree) invocation, annotatedExecutableType);
                returnTypeJava = returnType.getUnderlyingType();
            } else {
                returnTypeJava = methodType.getReturnType();
                returnType = annotatedExecutableType.getReturnType();
            }

        } else {
            returnTypeJava = TreeUtils.typeOf(invocation);
            returnType = typeFactory.getAnnotatedType(invocation);
        }

        if (map == null) {
            return new ProperType(returnType, returnTypeJava, context);
        }
        // A polymorphic qualifier has the same instantiation as in the parameter types.
        return InferenceType.create(returnType, returnTypeJava, map, qualifierVars, context, false);
    }

    /**
     * Returns a list of the parameter types of {@code InvocationType} where the vararg parameter
     * has been modified to match the arguments in {@code expression}.
     *
     * <p>For an unbound method reference, the first type is the type of the receiver. If that is an
     * array type, as for {@code String[]::clone}, its qualifiers are ignored; see {@link
     * #getUnboundArrayReceiverBound()}.
     *
     * @param map a mapping from type variable to inference variable
     * @param size the number of parameters to return; used to expand the vararg
     * @return a list of the parameter types of {@code InvocationType} where the vararg parameter
     *     has been modified to match the arguments in {@code expression}
     */
    public List<AbstractType> getParameterTypes(Theta map, int size) {
        int skip = numSyntheticParameters();
        List<AnnotatedTypeMirror> params =
                new ArrayList<>(
                        annotatedExecutableType
                                .getParameterTypes()
                                .subList(skip, annotatedExecutableType.getParameterTypes().size()));

        if (TreeUtils.isVarargsCall(invocation)) {
            AnnotatedArrayType vararg = (AnnotatedArrayType) params.remove(params.size() - 1);
            for (int i = params.size(); i < size; i++) {
                params.add(vararg.getComponentType());
            }
        }

        List<TypeMirror> paramsJava =
                new ArrayList<>(
                        methodType
                                .getParameterTypes()
                                .subList(skip, methodType.getParameterTypes().size()));

        if (TreeUtils.isVarargsCall(invocation)) {
            ArrayType vararg = (ArrayType) paramsJava.remove(paramsJava.size() - 1);
            for (int i = paramsJava.size(); i < size; i++) {
                paramsJava.add(vararg.getComponentType());
            }
        }
        List<AbstractType> result =
                InferenceType.create(params, paramsJava, map, qualifierVars, context);
        if (unboundReceiverType != null) {
            // The qualifiers of the components of an array type before :: are not those of the
            // array that the method is invoked on, which is the first parameter of the function
            // type. getUnboundArrayReceiverBound() has its primary qualifiers.
            result.add(
                    0,
                    InferenceType.create(
                            unboundReceiverType,
                            unboundReceiverType.getUnderlyingType(),
                            map,
                            qualifierVars,
                            context,
                            unboundReceiverType.getKind() == TypeKind.ARRAY));
        }
        return result;
    }

    /**
     * Returns {@code Object} with the primary qualifiers of the array type before {@code ::}, if
     * this method is the compile-time declaration of an unbound method reference whose type before
     * {@code ::} is an array type, such as {@code String[]::hashCode}. It is a supertype of the
     * first parameter of the function type, which is the array that this method is invoked on. The
     * first of {@link #getParameterTypes} is the array type as written, whose qualifiers are
     * ignored, because the qualifiers of its components cannot be written before {@code ::}.
     *
     * @return {@code Object} with the primary qualifiers of the array type before {@code ::}, or
     *     null if this method is not the compile-time declaration of an unbound array method
     *     reference
     */
    public @Nullable ProperType getUnboundArrayReceiverBound() {
        AnnotatedTypeMirror receiver = unboundArrayReceiverType();
        if (receiver == null) {
            return null;
        }
        ProperType object = context.inferenceTypeFactory.getObject();
        AnnotatedTypeMirror bound = object.getAnnotatedType().deepCopy();
        bound.replaceAnnotations(receiver.getAnnotations());
        return new ProperType(bound, object.getJavaType(), context);
    }

    /**
     * Returns true if this method is {@code clone}, as the compile-time declaration of an unbound
     * method reference whose type before {@code ::} is an array type, such as {@code
     * String[]::clone}. Its result has the type of the array that it is invoked on, which is the
     * first parameter of the function type. {@link #getReturnType} is the array type as written,
     * whose qualifiers are not those of that array.
     *
     * @return true if this method is {@code clone} of an unbound array method reference
     */
    public boolean isUnboundArrayClone() {
        AnnotatedTypeMirror receiver = unboundArrayReceiverType();
        return receiver != null
                && SyntheticArrays.isArrayClone(receiver, annotatedExecutableType.getElement());
    }

    /**
     * Returns the array type before {@code ::}, if this method is the compile-time declaration of
     * an unbound method reference whose type before {@code ::} is an array type.
     *
     * @return the array type before {@code ::} of an unbound method reference, or null if this
     *     method is not the compile-time declaration of an unbound array method reference
     */
    private @Nullable AnnotatedTypeMirror unboundArrayReceiverType() {
        return unboundReceiverType != null && unboundReceiverType.getKind() == TypeKind.ARRAY
                ? unboundReceiverType
                : null;
    }

    /**
     * Returns the parameter types. (Varags are not expanded.)
     *
     * @param map a mapping from type variable to inference variable
     * @return the parameter types
     */
    public List<AbstractType> getParameterTypes(Theta map) {
        return getParameterTypes(
                map, annotatedExecutableType.getParameterTypes().size() - numSyntheticParameters());
    }

    /**
     * Returns the number of leading parameters of the invoked constructor that do not correspond to
     * an argument of the invocation. The constructor of an anonymous class whose superclass is an
     * inner class takes the enclosing instance as its first parameter if the class instance
     * creation expression is qualified, as in {@code outer.new Inner<>() {}} (JLS 15.9.5.1).
     *
     * @return 1 if the first parameter of the invoked constructor is the enclosing instance of an
     *     anonymous class's superclass; otherwise, 0
     */
    private int numSyntheticParameters() {
        if (invocation instanceof NewClassTree) {
            NewClassTree newClassTree = (NewClassTree) invocation;
            if (newClassTree.getEnclosingExpression() != null
                    && newClassTree.getClassBody() != null
                    && ElementUtils.isAnonymousConstructor(annotatedExecutableType.getElement())) {
                return 1;
            }
        }
        return 0;
    }

    /**
     * Returns true if this method has type variables.
     *
     * @return true if this method has type variables
     */
    public boolean hasTypeVariables() {
        return !annotatedExecutableType.getTypeVariables().isEmpty();
    }

    /**
     * Returns the annotated type variables.
     *
     * @return the annotated type variables
     */
    public List<? extends AnnotatedTypeVariable> getAnnotatedTypeVariables() {
        return annotatedExecutableType.getTypeVariables();
    }

    /**
     * Returns the type variables.
     *
     * @return the type variables
     */
    public List<? extends TypeVariable> getTypeVariables() {
        return methodType.getTypeVariables();
    }

    /**
     * Returns true if this method is void.
     *
     * @return true if this method is void
     */
    public boolean isVoid() {
        return annotatedExecutableType.getReturnType().getKind() == TypeKind.VOID;
    }

    /**
     * Returns the annotated method type.
     *
     * @return the annotated method type
     */
    public AnnotatedExecutableType getAnnotatedType() {
        return annotatedExecutableType;
    }
}
