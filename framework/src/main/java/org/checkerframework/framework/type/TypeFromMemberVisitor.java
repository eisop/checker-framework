package org.checkerframework.framework.type;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ArrayTypeTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;

/**
 * Converts a field or methods tree into an AnnotatedTypeMirror. Using addAnnotations for innerType
 * can add multiple annotations from the same hierarchy, which is required to get the desired error
 * messages about duplicate annotations.
 *
 * @see org.checkerframework.framework.type.TypeFromTree
 */
class TypeFromMemberVisitor extends TypeFromTreeVisitor {

    @Override
    public AnnotatedTypeMirror visitVariable(VariableTree variableTree, AnnotatedTypeFactory f) {
        Element elt = TreeUtils.elementFromDeclaration(variableTree);

        // Create the ATM and add non-primary annotations
        AnnotatedTypeMirror result = null;
        // The type of a variable declared using `var` is computed from the type of its initializer,
        // the element type of the expression of an enhanced for loop, or the type of the record
        // component that a pattern variable is bound to. VariableTree#getType returns null for a
        // pattern variable in a record pattern on some javac versions.
        Supplier<@Nullable AnnotatedTypeMirror> computeVarType = null;
        boolean isVar = TreeUtils.isVariableTreeDeclaredUsingVar(variableTree);
        ExpressionTree initializer = variableTree.getInitializer();
        if (initializer != null) {
            if (isVar) {
                // getAnnotatedType returns a new type for an expression, so no copy is needed.
                computeVarType = () -> upperBoundOfCaptures(f.getAnnotatedType(initializer), f);
            }
        } else if (isVar || variableTree.getType() == null) {
            if (ElementUtils.isBindingVariable(elt)) {
                computeVarType =
                        () ->
                                varTypeFromSourceType(
                                        AnnotatedTypes.getRecordComponentType(f, variableTree), f);
            } else if (elt.getKind() == ElementKind.LOCAL_VARIABLE) {
                // A local variable declared using `var` without an initializer is the variable of
                // an enhanced for loop.
                computeVarType =
                        () -> varTypeFromSourceType(enhancedForElementType(variableTree, f), f);
            }
        }
        if (computeVarType != null) {
            // The type as first computed, with flow refinement; see
            // GenericAnnotatedTypeFactory#getVarType.
            result =
                    f instanceof GenericAnnotatedTypeFactory
                            ? ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) f)
                                    .getVarType(variableTree, computeVarType)
                            : computeVarType.get();
            if (result != null) {
                // Let normal defaulting happen for the primary annotation.
                result.clearAnnotations();
            }
        }
        if (result == null) {
            if (isVar || variableTree.getType() == null) {
                result = f.type(variableTree);
            } else {
                // (variableTree.getType() does not include the annotation before the type, so
                // those are added to the type below).
                result =
                        TypeFromTree.fromTypeTree(
                                f, variableTree.getType(), ElementUtils.enclosingTypeElement(elt));
            }
        }

        // Handle any annotations in variableTree.getModifiers().
        List<AnnotationMirror> modifierAnnos;
        List<? extends AnnotationTree> annoTrees = variableTree.getModifiers().getAnnotations();
        if (annoTrees != null && !annoTrees.isEmpty()) {
            modifierAnnos = TreeUtils.annotationsFromTypeAnnotationTrees(annoTrees);
        } else {
            modifierAnnos = Collections.emptyList();
        }

        // The type annotations of the element of such a type cannot be applied to it; the type
        // from the tree already has the annotations written in it.
        boolean typeFromTreeOnly =
                TreeUtils.containsInnerClassNamedThroughSubclass(
                        variableTree.getType(), ElementUtils.enclosingTypeElement(elt));
        if (!typeFromTreeOnly
                && (result.getKind() != TypeKind.TYPEVAR || modifierAnnos.isEmpty())) {
            // See comment in visitMethod
            ElementAnnotationApplier.apply(result, elt, f);
        }

        if (typeFromTreeOnly) {
            addDeclarationAnnotations(
                    result,
                    variableTree.getType(),
                    typeAnnotations(modifierAnnos),
                    elt.getAnnotationMirrors());
        } else if (result.getKind() == TypeKind.DECLARED
                &&
                // Annotations on enum constants are not in the TypeMirror and always apply to the
                // innermost type, so handle them in the else block.
                elt.getKind() != ElementKind.ENUM_CONSTANT) {
            // Decode the annotations from the type mirror because the annotations are already in
            // the correct place for enclosing types.  The annotations in
            // variableTree.getModifiers() might apply to the enclosing type or the type itself.
            // For example, @Tainted Outer.Inner y and @Tainted Inner x.
            // @Tainted is stored in variableTree.getModifiers() of the variable tree corresponding
            // to both x and y, but @Tainted applies to different types.
            AnnotatedDeclaredType annotatedDeclaredType = (AnnotatedDeclaredType) result;
            // The underlying type of result does not have all annotations, but the TypeMirror of
            // variableTree.getType() does.
            // VariableTree#getType returns null for binding variables from a
            // DeconstructionPatternTree.
            if (variableTree.getType() != null
                    && !TreeUtils.isVariableTreeDeclaredUsingVar(variableTree)) {
                DeclaredType declaredType = (DeclaredType) TreeUtils.typeOf(variableTree.getType());
                AnnotatedTypes.applyAnnotationsFromDeclaredType(
                        annotatedDeclaredType, declaredType);
            }

            // Handle declaration annotations
            for (AnnotationMirror anno : modifierAnnos) {
                if (!AnnotationUtils.isTypeUseAnnotation(anno)) {
                    // This does not treat Checker Framework compatqual annotations differently,
                    // because it's not clear whether the annotation should apply to the outermost
                    // enclosing type or the innermost.
                    result.addAnnotation(anno);
                }
                // If anno is not a declaration annotation, it should have been applied in the call
                // to applyAnnotationsFromDeclaredType above.
            }
        } else {
            // Add the primary annotation from the variableTree.getModifiers();
            AnnotatedTypeMirror innerType = AnnotatedTypes.innerMostType(result);
            for (AnnotationMirror anno : modifierAnnos) {
                // The code here is similar to
                // org.checkerframework.framework.util.element.ElementAnnotationUtil.addDeclarationAnnotationsFromElement.
                if (AnnotationUtils.isTypeUseAnnotation(anno)
                        // Always treat Checker Framework annotations as type annotations.
                        || AnnotationUtils.annotationName(anno)
                                .startsWith("org.checkerframework")) {
                    // Type annotations apply to the innermost type.
                    innerType.addAnnotation(anno);
                } else {
                    // Declaration annotations apply to the outer type.
                    result.addAnnotation(anno);
                }
            }
        }

        AnnotatedTypeMirror lambdaParamType = inferLambdaParamAnnotations(f, result, elt);
        if (lambdaParamType != null) {
            return lambdaParamType;
        }
        return result;
    }

    @Override
    public AnnotatedTypeMirror visitMethod(MethodTree tree, AnnotatedTypeFactory f) {
        ExecutableElement elt = TreeUtils.elementFromDeclaration(tree);

        AnnotatedExecutableType result =
                (AnnotatedExecutableType) f.toAnnotatedType(elt.asType(), false);
        result.setElement(elt);
        f.initializeAtm(result);

        // Make sure the return type field gets initialized... otherwise
        // some code throws NPE. This should be cleaned up.
        result.getReturnType();

        // TODO: Needed to visit parameter types, etc.
        // It would be nicer if this didn't decode the information from the Element and
        // instead also used the Tree. If this is implemented, then care needs to be taken to put
        // any alias declaration annotations in the correct place for return types that are arrays.
        // This would be similar to
        // org.checkerframework.framework.util.element.ElementAnnotationUtil.addDeclarationAnnotationsFromElement.
        ElementAnnotationApplier.apply(result, elt, f);
        return result;
    }

    /**
     * Replaces the return type and the parameter types of {@code methodType}, the type of a method
     * declared in source code, that name a member class through a subclass of the class that
     * declares it by the types of their trees, as {@link #visitVariable} does for a variable. See
     * {@link TreeUtils#containsInnerClassNamedThroughSubclass}. {@link ElementAnnotationApplier}
     * does not apply the type annotations of the element to such types.
     *
     * @param methodType the type of {@code elt}, side-effected
     * @param elt a method or constructor
     * @param f the annotated type factory
     */
    /*package-private*/ static void useTypesFromTreesForMemberClassesThroughSubclasses(
            AnnotatedExecutableType methodType, ExecutableElement elt, AnnotatedTypeFactory f) {
        if (!ElementUtils.isElementFromSourceCode(elt)) {
            return;
        }
        Tree returnTypeTree = ElementAnnotationApplier.getReturnTypeTree(elt, f);
        TypeElement scope = ElementUtils.enclosingTypeElement(elt);
        if (TreeUtils.containsInnerClassNamedThroughSubclass(returnTypeTree, scope)) {
            AnnotatedTypeMirror returnType = TypeFromTree.fromTypeTree(f, returnTypeTree, scope);
            // The type annotations written before the return type are in the modifiers of the
            // method or, for a generated record accessor, of the record component. The
            // declaration annotations are those of the method element, which for an accessor are
            // those of the component that apply to methods.
            Tree returnDecl = ElementAnnotationApplier.getReturnTypeDeclaration(elt, f);
            ModifiersTree modifiers =
                    returnDecl instanceof MethodTree
                            ? ((MethodTree) returnDecl).getModifiers()
                            : ((VariableTree) returnDecl).getModifiers();
            addDeclarationAnnotations(
                    returnType,
                    returnTypeTree,
                    typeAnnotations(
                            TreeUtils.annotationsFromTypeAnnotationTrees(
                                    modifiers.getAnnotations())),
                    elt.getAnnotationMirrors());
            methodType.setReturnType(returnType);
        }

        Tree decl = f.declarationFromElement(elt);
        if (!(decl instanceof MethodTree)) {
            return;
        }
        List<? extends VariableTree> paramTrees = ((MethodTree) decl).getParameters();
        List<AnnotatedTypeMirror> paramTypes = methodType.getParameterTypes();
        if (paramTrees.size() != paramTypes.size()) {
            return;
        }
        List<AnnotatedTypeMirror> newParamTypes = null;
        for (int i = 0; i < paramTrees.size(); i++) {
            VariableTree paramTree = paramTrees.get(i);
            if (TreeUtils.containsInnerClassNamedThroughSubclass(paramTree.getType(), scope)) {
                if (newParamTypes == null) {
                    newParamTypes = new ArrayList<>(paramTypes);
                }
                newParamTypes.set(i, TypeFromTree.fromMember(f, paramTree));
            }
        }
        if (newParamTypes != null) {
            if (methodType.isVarargs()) {
                methodType.setVarargType(
                        (AnnotatedArrayType) newParamTypes.get(newParamTypes.size() - 1));
            }
            methodType.setParameterTypes(Collections.unmodifiableList(newParamTypes));
        }
    }

    /**
     * Adds the annotations of a declaration whose type tree {@code typeTree} names a member class
     * through a subclass to {@code type}, the type of {@code typeTree}, which already has the
     * annotations written in {@code typeTree}. This is used instead of applying the annotations of
     * the element, as javac writes their positions within the written type; see {@link
     * TreeUtils#containsInnerClassNamedThroughSubclass}.
     *
     * <p>A type annotation written before {@code typeTree}, in the modifiers of the declaration,
     * applies to the innermost component type of an array type, and there, or in a type that is not
     * an array, to the leftmost type of the written name of a declared type (JLS 9.7.4), as {@code
     * Outer} in {@code @A Outer.Inner}. A declaration annotation of the element applies as in
     * {@link org.checkerframework.framework.util.element.ElementAnnotationUtil}: to {@code type},
     * except that a Checker Framework annotation applies to the innermost component type of an
     * array type. An annotation that is both, such as one targeting {@code TYPE_USE} and {@code
     * FIELD}, applies in both ways, as when the annotations of the element are applied.
     *
     * @param type the type of {@code typeTree}, side-effected
     * @param typeTree the type tree of a declaration
     * @param typeAnnos the type annotations in the modifiers of the declaration
     * @param declAnnos the annotations of the element of the declaration
     */
    private static void addDeclarationAnnotations(
            AnnotatedTypeMirror type,
            Tree typeTree,
            List<? extends AnnotationMirror> typeAnnos,
            List<? extends AnnotationMirror> declAnnos) {
        AnnotatedTypeMirror innerType = AnnotatedTypes.innerMostType(type);
        if (!typeAnnos.isEmpty()) {
            Tree innerTypeTree = typeTree;
            while (true) {
                if (innerTypeTree instanceof AnnotatedTypeTree) {
                    innerTypeTree = ((AnnotatedTypeTree) innerTypeTree).getUnderlyingType();
                } else if (innerTypeTree instanceof ArrayTypeTree) {
                    innerTypeTree = ((ArrayTypeTree) innerTypeTree).getType();
                } else {
                    break;
                }
            }
            AnnotatedTypeMirror target =
                    innerType.getKind() == TypeKind.DECLARED
                            ? leftmostWrittenType((AnnotatedDeclaredType) innerType, innerTypeTree)
                            : innerType;
            if (target != null) {
                target.addAnnotations(typeAnnos);
            }
        }
        for (AnnotationMirror anno : declAnnos) {
            if (type.getKind() == TypeKind.ARRAY
                    && AnnotationUtils.annotationName(anno).startsWith("org.checkerframework")) {
                innerType.addAnnotation(anno);
            } else {
                type.addAnnotation(anno);
            }
        }
    }

    /**
     * Returns the type annotations among {@code annos}.
     *
     * @param annos annotations
     * @return the type annotations among {@code annos}
     */
    private static List<AnnotationMirror> typeAnnotations(List<? extends AnnotationMirror> annos) {
        List<AnnotationMirror> result = new ArrayList<>(annos.size());
        for (AnnotationMirror anno : annos) {
            if (AnnotationUtils.isTypeUseAnnotation(anno)) {
                result.add(anno);
            }
        }
        return result;
    }

    /**
     * Returns the part of {@code type} for the leftmost type of its written name {@code typeTree},
     * to which an annotation written before the name applies: {@code type} itself, or for an inner
     * class named through its enclosing types, the outermost of them. A written enclosing type that
     * is a subclass of the class that declares the inner class corresponds to the enclosing type of
     * the declaring class, as in {@link TypeFromTypeTreeVisitor}.
     *
     * @param type the type of {@code typeTree}
     * @param typeTree the tree of a declared type
     * @return the part of {@code type} for the leftmost type of {@code typeTree}, or null if the
     *     written name has more enclosing types than {@code type}, as {@code Outer} in {@code
     *     Outer<String>.Sub<String>.Inner} for an {@code Inner} declared in a static class {@code
     *     Super}, a superclass of {@code Sub}
     */
    private static @Nullable AnnotatedDeclaredType leftmostWrittenType(
            AnnotatedDeclaredType type, Tree typeTree) {
        AnnotatedDeclaredType current = type;
        Tree name = typeTree;
        while (true) {
            if (name instanceof AnnotatedTypeTree) {
                name = ((AnnotatedTypeTree) name).getUnderlyingType();
            }
            if (name instanceof ParameterizedTypeTree) {
                name = ((ParameterizedTypeTree) name).getType();
            }
            if (!(name instanceof MemberSelectTree)) {
                return current;
            }
            MemberSelectTree select = (MemberSelectTree) name;
            Element member = TreeUtils.elementFromUse(select);
            if (!(member instanceof TypeElement)
                    || ElementUtils.isStatic(member)
                    || !(member.getEnclosingElement() instanceof TypeElement)) {
                // The qualifier is a package or a class that only scopes the name.
                return current;
            }
            AnnotatedDeclaredType enclosing = current.getEnclosingType();
            if (enclosing == null) {
                return null;
            }
            current = enclosing;
            name = select.getExpression();
        }
    }

    /**
     * Returns the type of the lambda parameter, or null if paramElement is not a lambda parameter.
     *
     * @return the type of the lambda parameter, or null if paramElement is not a lambda parameter
     */
    private static @Nullable AnnotatedTypeMirror inferLambdaParamAnnotations(
            AnnotatedTypeFactory f, AnnotatedTypeMirror lambdaParam, Element paramElement) {
        if (paramElement.getKind() != ElementKind.PARAMETER
                || f.declarationFromElement(paramElement) == null
                || f.getPath(f.declarationFromElement(paramElement)) == null
                || f.getPath(f.declarationFromElement(paramElement)).getParentPath() == null) {

            return null;
        }
        Tree declaredInTree =
                f.getPath(f.declarationFromElement(paramElement)).getParentPath().getLeaf();
        if (declaredInTree instanceof LambdaExpressionTree
                && TreeUtils.isImplicitlyTypedLambda(declaredInTree)) {
            LambdaExpressionTree lambdaDecl = (LambdaExpressionTree) declaredInTree;
            int index = lambdaDecl.getParameters().indexOf(f.declarationFromElement(paramElement));
            AnnotatedExecutableType functionType = f.getFunctionTypeFromTree(lambdaDecl);
            AnnotatedTypeMirror funcTypeParam = functionType.getParameterTypes().get(index);
            // During type argument inference, the type of the parameters is assumed to be the
            // same as the function parameter.
            // (https://docs.oracle.com/javase/specs/jls/se11/html/jls-18.html#jls-18.2.1).  So if
            // the underlying types are not the same type, then assume the lambda parameter is the
            // same as the function type. (Use the erased types because the type arguments are not
            // substituted when the annotated type arguments are.)
            if (TypesUtils.isErasedSubtype(
                    funcTypeParam.underlyingType, lambdaParam.underlyingType, f.types)) {
                return AnnotatedTypes.asSuper(f, funcTypeParam, lambdaParam);
            }
            return funcTypeParam;
        }
        return null;
    }

    /**
     * Returns the type of a variable declared using {@code var}, or of a pattern variable without a
     * type tree, computed from {@code type}, the type from which javac computes it: the type of the
     * initializer, the element type of the expression of an enhanced for loop, or the type of a
     * record component. A wildcard or a captured type variable, also as the component type of an
     * array type, is replaced by its upper bound, as javac does for the type of the variable, so
     * that an assignment to the variable is checked against that bound. Captured type variables in
     * the type arguments of the bound are kept, rather than replaced by javac's further projection,
     * which would lose their annotations and those of the other type arguments.
     *
     * @param type the type from which javac computes the type of the variable, or null; not
     *     modified
     * @param f the type factory
     * @return a new type that shares no components with {@code type}, which the caller may modify
     *     or freeze; or null if {@code type} is null, then the type of the variable is javac's type
     * @see #upperBoundOfCaptures(AnnotatedTypeMirror, AnnotatedTypeFactory)
     */
    /*package-private*/ static @Nullable AnnotatedTypeMirror varTypeFromSourceType(
            @Nullable AnnotatedTypeMirror type, AnnotatedTypeFactory f) {
        return type == null ? null : upperBoundOfCaptures(type, f).deepCopy();
    }

    /**
     * Returns {@code type} with a wildcard or a captured type variable, at the top level or as the
     * component type of an array type, replaced by its upper bound. Unlike {@link
     * #varTypeFromSourceType}, this does not copy: use it only to read the result, or if {@code
     * type} is not used afterwards.
     *
     * @param type a type; not modified
     * @param f the type factory
     * @return {@code type}, or a type that can share components with it
     */
    /*package-private*/ static AnnotatedTypeMirror upperBoundOfCaptures(
            AnnotatedTypeMirror type, AnnotatedTypeFactory f) {
        if (type.getKind() == TypeKind.WILDCARD) {
            return upperBoundOfCaptures(((AnnotatedWildcardType) type).getExtendsBound(), f);
        }
        if (TypesUtils.isCapturedTypeVariable(type.getUnderlyingType())) {
            return upperBoundOfCaptures(((AnnotatedTypeVariable) type).getUpperBound(), f);
        }
        if (type.getKind() == TypeKind.ARRAY) {
            AnnotatedTypeMirror component = ((AnnotatedArrayType) type).getComponentType();
            AnnotatedTypeMirror bound = upperBoundOfCaptures(component, f);
            @SuppressWarnings("interning:not.interned") // Whether the component was replaced.
            boolean isComponent = bound == component;
            if (isComponent) {
                return type;
            }
            AnnotatedArrayType result =
                    (AnnotatedArrayType)
                            AnnotatedTypeMirror.createType(
                                    f.types.getArrayType(bound.getUnderlyingType()), f, false);
            result.addAnnotations(type.getAnnotations());
            result.setComponentType(bound);
            return result;
        }
        return type;
    }

    /**
     * Returns the type of an element of the expression of the enhanced for loop whose variable is
     * {@code variableTree}, or null if {@code variableTree} is not the variable of an enhanced for
     * loop.
     *
     * @param variableTree a variable
     * @param f the type factory
     * @return the element type, or null
     */
    private static @Nullable AnnotatedTypeMirror enhancedForElementType(
            VariableTree variableTree, AnnotatedTypeFactory f) {
        TreePath path = f.getPath(variableTree);
        if (path == null || path.getParentPath() == null) {
            return null;
        }
        Tree parent = path.getParentPath().getLeaf();
        if (!(parent instanceof EnhancedForLoopTree)) {
            return null;
        }
        EnhancedForLoopTree loop = (EnhancedForLoopTree) parent;
        @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
        boolean isLoopVariable = loop.getVariable() == variableTree;
        if (!isLoopVariable) {
            return null;
        }
        return f.getIterableElementType(loop.getExpression());
    }
}
