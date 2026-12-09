package org.checkerframework.framework.type;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ArrayTypeTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
        AnnotatedTypeMirror result;
        // Propagate initializer annotated type to variable if declared using var.
        // Skip propagation of annotations when initializer can be null.
        // E.g.
        // for (var i : list) {}
        if (variableTree.getInitializer() != null
                && TreeUtils.isVariableTreeDeclaredUsingVar(variableTree)) {
            // BaseTypeVisitor#visitVariable does not need to check the type of `var` declarations.
            result = f.getAnnotatedType(variableTree.getInitializer());
            // Let normal defaulting happen for the primary annotation.
            result.clearAnnotations();
        } else if (variableTree.getType() == null
                || TreeUtils.isVariableTreeDeclaredUsingVar(variableTree)) {
            // VariableTree#getType returns null for binding variables from a
            // DeconstructionPatternTree.
            result = f.type(variableTree);
        } else {
            // (variableTree.getType() does not include the annotation before the type, so those
            // are added to the type below).
            result = TypeFromTree.fromTypeTree(f, variableTree.getType());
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
                TreeUtils.containsInnerClassNamedThroughSubclass(variableTree.getType());
        if (!typeFromTreeOnly
                && (result.getKind() != TypeKind.TYPEVAR || modifierAnnos.isEmpty())) {
            // See comment in visitMethod
            ElementAnnotationApplier.apply(result, elt, f);
        }

        if (typeFromTreeOnly) {
            addModifierAnnotations(result, variableTree.getType(), modifierAnnos);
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
        if (TreeUtils.containsInnerClassNamedThroughSubclass(returnTypeTree)) {
            AnnotatedTypeMirror returnType = TypeFromTree.fromTypeTree(f, returnTypeTree);
            // The type annotations written before the return type are in the modifiers of the
            // method or, for a generated record accessor, of the record component. The
            // declaration annotations are those of the method element, which for an accessor are
            // those of the component that apply to methods.
            Tree returnDecl = ElementAnnotationApplier.getReturnTypeDeclaration(elt, f);
            ModifiersTree modifiers =
                    returnDecl instanceof MethodTree
                            ? ((MethodTree) returnDecl).getModifiers()
                            : ((VariableTree) returnDecl).getModifiers();
            List<AnnotationMirror> annos = new ArrayList<>();
            for (AnnotationMirror anno :
                    TreeUtils.annotationsFromTypeAnnotationTrees(modifiers.getAnnotations())) {
                if (AnnotationUtils.isTypeUseAnnotation(anno)) {
                    annos.add(anno);
                }
            }
            for (AnnotationMirror anno : elt.getAnnotationMirrors()) {
                if (!AnnotationUtils.isTypeUseAnnotation(anno)) {
                    annos.add(anno);
                }
            }
            addModifierAnnotations(returnType, returnTypeTree, annos);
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
            if (TreeUtils.containsInnerClassNamedThroughSubclass(paramTree.getType())) {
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
     * Adds the annotations written in the modifiers of a declaration, before its type tree {@code
     * typeTree}, to {@code type}, the type of {@code typeTree}. This is used instead of applying
     * the annotations of the element when {@code typeTree} names a member class through a subclass,
     * as javac writes their positions within the written type; see {@link
     * TreeUtils#containsInnerClassNamedThroughSubclass}.
     *
     * <p>A type annotation applies to the innermost component type of an array type, and there, or
     * in a type that is not an array, to the leftmost type of the written name of a declared type
     * (JLS 9.7.4), as {@code Outer} in {@code @A Outer.Inner}, and otherwise to the type itself. It
     * is dropped if the leftmost type of the written name is not an enclosing type of {@code type},
     * as for an annotation on {@code Outer} in {@code @A Outer<String>.Sub<String>.Inner}, whose
     * type is {@code Super<String>.Inner}. A declaration annotation applies as in {@link
     * org.checkerframework.framework.util.element.ElementAnnotationUtil}: to {@code type}, except
     * that a Checker Framework annotation applies to the innermost component type of an array type.
     *
     * @param type the type of {@code typeTree}, side-effected
     * @param typeTree the type tree of a declaration
     * @param annos the annotations in the modifiers of the declaration
     */
    private static void addModifierAnnotations(
            AnnotatedTypeMirror type, Tree typeTree, List<? extends AnnotationMirror> annos) {
        if (annos.isEmpty()) {
            return;
        }
        AnnotatedTypeMirror innerType = AnnotatedTypes.innerMostType(type);
        Tree innerTypeTree = typeTree;
        while (innerTypeTree instanceof ArrayTypeTree) {
            innerTypeTree = ((ArrayTypeTree) innerTypeTree).getType();
        }
        for (AnnotationMirror anno : annos) {
            if (AnnotationUtils.isTypeUseAnnotation(anno)) {
                AnnotatedTypeMirror target =
                        innerType.getKind() == TypeKind.DECLARED
                                ? leftmostWrittenType(
                                        (AnnotatedDeclaredType) innerType, innerTypeTree)
                                : innerType;
                if (target != null) {
                    target.addAnnotation(anno);
                }
            } else if (type.getKind() == TypeKind.ARRAY
                    && AnnotationUtils.annotationName(anno).startsWith("org.checkerframework")) {
                innerType.addAnnotation(anno);
            } else {
                type.addAnnotation(anno);
            }
        }
    }

    /**
     * Returns the part of {@code type} for the leftmost type of its written name {@code typeTree},
     * to which an annotation written before the name applies: {@code type} itself, or for an inner
     * class named through its enclosing types, the outermost of them.
     *
     * @param type the type of {@code typeTree}
     * @param typeTree the tree of a declared type
     * @return the part of {@code type} for the leftmost type of {@code typeTree}, or null if {@code
     *     typeTree} names an inner class through a subclass of the class that declares it at a
     *     level, so that the leftmost type is not an enclosing type of {@code type}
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
            if (!(member instanceof TypeElement) || ElementUtils.isStatic(member)) {
                // The qualifier is a package or a class that only scopes the name.
                return current;
            }
            ExpressionTree qualifier = select.getExpression();
            TypeElement qualifierClass = TypesUtils.getTypeElement(TreeUtils.typeOf(qualifier));
            AnnotatedDeclaredType enclosing = current.getEnclosingType();
            if (enclosing == null
                    || qualifierClass == null
                    || !qualifierClass.equals(enclosing.getUnderlyingType().asElement())) {
                return null;
            }
            current = enclosing;
            name = qualifier;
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
}
