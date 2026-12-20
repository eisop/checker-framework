package org.checkerframework.framework.type;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.ArrayTypeTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IntersectionTypeTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.UnionTypeTree;
import com.sun.source.tree.WildcardTree;
import com.sun.source.util.TreePath;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Symbol.TypeVariableSymbol;
import com.sun.tools.javac.code.Type.TypeVar;
import com.sun.tools.javac.code.Type.WildcardType;
import com.sun.tools.javac.tree.JCTree.JCWildcard;

import org.checkerframework.checker.interning.qual.FindDistinct;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.CollectionsPlume;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;

/**
 * Converts type trees into AnnotatedTypeMirrors.
 *
 * @see org.checkerframework.framework.type.TypeFromTree
 */
class TypeFromTypeTreeVisitor extends TypeFromTreeVisitor {

    /**
     * The class in whose body the simple names of the type tree being visited are looked up, or
     * null to determine it from the path of the tree. Set by {@link TypeFromTree#fromTypeTree(
     * AnnotatedTypeFactory, Tree, TypeElement)}.
     */
    private @Nullable TypeElement scope;

    /**
     * Sets the class in whose body the simple names of the type tree to visit are looked up.
     *
     * @param scope the class, or null to determine it from the path of the tree
     * @return the previous value
     */
    /*package-private*/ @Nullable TypeElement setScope(@Nullable TypeElement scope) {
        TypeElement previous = this.scope;
        this.scope = scope;
        return previous;
    }

    /**
     * The classes that {@link #restoreWrittenEnclosingType} is viewing as the class that declares a
     * member class, with the factories that do so. The visitor is shared by all factories, and a
     * factory can visit the tree of another.
     */
    private final IdentityHashMap<TypeElement, List<AnnotatedTypeFactory>> viewingAsDeclaringClass =
            new IdentityHashMap<>();

    /** Creates a TypeFromTypeTreeVisitor. */
    public TypeFromTypeTreeVisitor() {}

    /**
     * A mapping from TypeParameterTree to its type. This is used to correctly initialize recursive
     * type variables.
     */
    private final Map<TypeParameterTree, AnnotatedTypeVariable> visitedTypeParameter =
            new HashMap<>();

    /**
     * The annotated references to a type variable within its own bounds, each with the type
     * variable whose bounds are being visited. Such a reference is a distinct type variable, which
     * gets its bounds once the bounds of the type variable are set.
     */
    private final List<AnnotatedTypeVariable[]> annotatedRecursiveUses = new ArrayList<>(2);

    /**
     * Returns true if {@code type} is itself one of the type variables whose bounds are being
     * visited.
     *
     * @param type a type
     * @return true if {@code type} is a type variable whose bounds are being visited
     */
    @SuppressWarnings("interning:not.interned") // looking for the type variable itself
    private boolean isTypeParameterBeingVisited(AnnotatedTypeMirror type) {
        for (AnnotatedTypeVariable typeVar : visitedTypeParameter.values()) {
            if (typeVar == type) {
                return true;
            }
        }
        return false;
    }

    @Override
    public AnnotatedTypeMirror visitAnnotatedType(AnnotatedTypeTree tree, AnnotatedTypeFactory f) {
        AnnotatedTypeMirror type = visit(tree.getUnderlyingType(), f);
        if (type == null) { // e.g., for receiver type
            type = f.toAnnotatedType(f.types.getNoType(TypeKind.NONE), false);
        }
        assert AnnotatedTypeFactory.validAnnotatedType(type);
        List<? extends AnnotationMirror> annos = TreeUtils.annotationsFromTree(tree);

        if (type.getKind() == TypeKind.WILDCARD) {
            // Work-around for https://github.com/eisop/checker-framework/issues/17
            // For an annotated wildcard tree tree, the type attached to the
            // tree is a WildcardType with a correct bound (set to the type
            // variable which the wildcard instantiates). The underlying type is
            // also a WildcardType but with a bound of null. Here we update the
            // bound of the underlying WildcardType to be consistent.
            WildcardType wildcardAttachedToNode = (WildcardType) TreeUtils.typeOf(tree);
            WildcardType underlyingWildcard = (WildcardType) type.getUnderlyingType();
            underlyingWildcard.withTypeVar(wildcardAttachedToNode.bound);
            // End of work-around

            AnnotatedWildcardType wctype = ((AnnotatedWildcardType) type);
            ExpressionTree underlyingTree = tree.getUnderlyingType();

            if (underlyingTree.getKind() == Tree.Kind.UNBOUNDED_WILDCARD) {
                // primary annotations on unbounded wildcard types apply to both bounds
                wctype.getExtendsBound().addAnnotations(annos);
                wctype.getSuperBound().addAnnotations(annos);
            } else if (underlyingTree.getKind() == Tree.Kind.EXTENDS_WILDCARD) {
                wctype.getSuperBound().addAnnotations(annos);
            } else if (underlyingTree.getKind() == Tree.Kind.SUPER_WILDCARD) {
                wctype.getExtendsBound().addAnnotations(annos);
            } else {
                throw new BugInCF(
                        "Unexpected kind for type.  tree="
                                + tree
                                + " type="
                                + type
                                + " kind="
                                + underlyingTree.getKind());
            }
        } else {
            if (type.getKind() == TypeKind.TYPEVAR
                    && !annos.isEmpty()
                    && isTypeParameterBeingVisited(type)) {
                // An annotation on a reference to a type variable within its own bounds, as in
                // `T extends Comparable<@Nullable T>`, applies to that reference only, but the
                // reference is the type variable itself, whose bounds are being visited. Use a
                // distinct type variable, which gets its bounds in visitTypeParameter.
                AnnotatedTypeVariable typeVar = (AnnotatedTypeVariable) type;
                AnnotatedTypeVariable use =
                        (AnnotatedTypeVariable)
                                AnnotatedTypeMirror.createType(
                                        typeVar.getUnderlyingType(), f, false);
                annotatedRecursiveUses.add(new AnnotatedTypeVariable[] {use, typeVar});
                type = use;
            }
            type.addAnnotations(annos);
        }

        return type;
    }

    @Override
    public AnnotatedTypeMirror visitArrayType(ArrayTypeTree tree, AnnotatedTypeFactory f) {
        AnnotatedTypeMirror component = visit(tree.getType(), f);

        AnnotatedTypeMirror result = f.type(tree);
        assert result instanceof AnnotatedArrayType;
        ((AnnotatedArrayType) result).setComponentType(component);
        return result;
    }

    @Override
    public AnnotatedTypeMirror visitParameterizedType(
            ParameterizedTypeTree tree, AnnotatedTypeFactory f) {
        ClassSymbol baseType = (ClassSymbol) TreeUtils.elementFromTree(tree.getType());
        updateWildcardBounds(tree.getTypeArguments(), baseType.getTypeParameters());

        List<AnnotatedTypeMirror> args =
                CollectionsPlume.mapList((Tree t) -> visit(t, f), tree.getTypeArguments());

        AnnotatedTypeMirror result = f.type(tree); // use creator?
        AnnotatedTypeMirror atype = visit(tree.getType(), f);
        result.addAnnotations(atype.getAnnotationsField());
        // For a qualified type such as Outer<@Anno String>.Inner<String>, f.type(tree) loses the
        // annotations written on the type arguments of the enclosing type. The visit of
        // tree.getType() restores them; see restoreWrittenEnclosingType. An annotation on the
        // simple name, as in Outer<@Anno String>.@Anno2 Inner<String>, wraps the qualified name.
        Tree nameTree = tree.getType();
        if (nameTree instanceof AnnotatedTypeTree) {
            nameTree = ((AnnotatedTypeTree) nameTree).getUnderlyingType();
        }
        if (nameTree instanceof MemberSelectTree
                && result instanceof AnnotatedDeclaredType
                && atype instanceof AnnotatedDeclaredType) {
            AnnotatedDeclaredType writtenEnclosing =
                    ((AnnotatedDeclaredType) atype).getEnclosingType();
            if (writtenEnclosing != null) {
                ((AnnotatedDeclaredType) result).setEnclosingType(writtenEnclosing);
            }
        }
        if (nameTree instanceof IdentifierTree) {
            adaptEnclosingTypeOfSimpleName(result, tree, f);
        }
        // new ArrayList<>() type is AnnotatedExecutableType for some reason

        // Don't initialize the type arguments if they are empty. The type arguments might be a
        // diamond which should be inferred.
        if (result instanceof AnnotatedDeclaredType && !args.isEmpty()) {
            assert result instanceof AnnotatedDeclaredType : tree + " --> " + result;
            ((AnnotatedDeclaredType) result).setTypeArguments(args);
        }
        return result;
    }

    /**
     * Work around a bug in javac 9 where sometimes the bound field is set to the transitive
     * supertype's type parameter instead of the type parameter which the wildcard directly
     * instantiates. See https://github.com/eisop/checker-framework/issues/18
     *
     * <p>Sets each wildcard type argument's bound from typeArgs to the corresponding type parameter
     * from typeParams.
     *
     * <p>If typeArgs.isEmpty() the method does nothing and returns. Otherwise, typeArgs.size() has
     * to be equal to typeParams.size().
     *
     * <p>For each wildcard type argument and corresponding type parameter, sets the
     * WildcardType.bound field to the corresponding type parameter, if and only if the owners of
     * the existing bound and the type parameter are different.
     *
     * <p>In scenarios where the bound's owner is the same, we don't want to replace a
     * capture-converted bound in the wildcard type with a non-capture-converted bound given by the
     * type parameter declaration.
     *
     * @param typeArgs the type of the arguments at (e.g., at the call side)
     * @param typeParams the type of the formal parameters (e.g., at the method declaration)
     */
    @SuppressWarnings("interning:not.interned") // workaround for javac bug
    private void updateWildcardBounds(
            List<? extends Tree> typeArgs, List<TypeVariableSymbol> typeParams) {
        if (typeArgs.isEmpty()) {
            // Nothing to do for empty type arguments.
            return;
        }
        assert typeArgs.size() == typeParams.size();

        Iterator<? extends Tree> typeArgsItr = typeArgs.iterator();
        Iterator<TypeVariableSymbol> typeParamsItr = typeParams.iterator();
        while (typeArgsItr.hasNext()) {
            Tree typeArg = typeArgsItr.next();
            TypeVariableSymbol typeParam = typeParamsItr.next();
            if (typeArg instanceof WildcardTree) {
                TypeVar typeVar = (TypeVar) typeParam.asType();
                WildcardType wcType = (WildcardType) ((JCWildcard) typeArg).type;
                if (wcType.bound != null
                        && wcType.bound.tsym != null
                        && typeVar.tsym != null
                        && wcType.bound.tsym.owner != typeVar.tsym.owner) {
                    wcType.withTypeVar(typeVar);
                }
            }
        }
    }

    @Override
    public AnnotatedTypeMirror visitPrimitiveType(PrimitiveTypeTree tree, AnnotatedTypeFactory f) {
        return f.type(tree);
    }

    @Override
    public AnnotatedTypeVariable visitTypeParameter(
            TypeParameterTree tree, @FindDistinct AnnotatedTypeFactory f) {
        AnnotatedTypeVariable cached = visitedTypeParameter.get(tree);
        if (cached != null) {
            return cached;
        }

        AnnotatedTypeVariable result = (AnnotatedTypeVariable) f.type(tree);
        // If this type parameter is recursive and it is found again while visiting the bounds, then
        // use the same AnnotateTypeVariable object.
        visitedTypeParameter.put(tree, result);

        List<AnnotatedTypeMirror> bounds = new ArrayList<>(tree.getBounds().size());
        for (Tree t : tree.getBounds()) {
            bounds.add(visit(t, f));
        }
        visitedTypeParameter.remove(tree);

        List<? extends AnnotationMirror> annotations = TreeUtils.annotationsFromTree(tree);
        result.getLowerBound().addAnnotations(annotations);

        switch (bounds.size()) {
            case 0:
                break;
            case 1:
                result.setUpperBound(bounds.get(0));
                break;
            default:
                AnnotatedIntersectionType intersection =
                        (AnnotatedIntersectionType) result.getUpperBound();
                intersection.setBounds(bounds);
                // Do not summarize the bounds here: doing so now, from only their explicit
                // annotations, would homogenize an explicitly annotated bound onto the others
                // before defaulting has run, pre-empting a bare bound's own default (e.g.
                // @DefaultQualifierForUse) even in a hierarchy that bound doesn't conflict in.
                // QualifierDefaults calls AnnotatedIntersectionType#summarizeBounds instead, after
                // each bound has been defaulted on its own.
        }

        // Usually there are none; checking first avoids allocating an iterator.
        if (!annotatedRecursiveUses.isEmpty()) {
            for (Iterator<AnnotatedTypeVariable[]> it = annotatedRecursiveUses.iterator();
                    it.hasNext(); ) {
                AnnotatedTypeVariable[] useAndTypeVar = it.next();
                @SuppressWarnings("interning:not.interned") // looking for the type variable itself
                boolean isUseOfResult = useAndTypeVar[1] == result;
                if (isUseOfResult) {
                    // Copies of only the parts that the annotations of the use change keep the
                    // type finite, and the annotations of the use do not change the bounds of the
                    // type variable.
                    useAndTypeVar[0].setLowerBound(
                            new QualifiedCopier().visit(result.getLowerBound()));
                    useAndTypeVar[0].setUpperBound(
                            new QualifiedCopier().visit(result.getUpperBound()));
                    it.remove();
                }
            }
        }

        return result;
    }

    @Override
    public AnnotatedTypeMirror visitWildcard(WildcardTree tree, AnnotatedTypeFactory f) {
        AnnotatedTypeMirror bound = visit(tree.getBound(), f);
        AnnotatedTypeMirror result = f.type(tree);
        assert result instanceof AnnotatedWildcardType;
        f.initializeAtm(result);

        // for wildcards unlike type variables there are bounds that differ in type from
        // result.  These occur for RAW types.  In this case, use the newly created bound
        // rather than merging into result
        if (tree.getKind() == Tree.Kind.SUPER_WILDCARD) {
            ((AnnotatedWildcardType) result).setSuperBound(bound);

        } else if (tree.getKind() == Tree.Kind.EXTENDS_WILDCARD) {
            ((AnnotatedWildcardType) result).setExtendsBound(bound);
        }
        return result;
    }

    /**
     * If a tree is can be found for the declaration of the type variable {@code type}, then a
     * {@link AnnotatedTypeVariable} is returned with explicit annotations from the type variables
     * declared bounds. If a tree cannot be found, then {@code type}, converted to a use, is
     * returned.
     *
     * @param type type variable used to find declaration tree
     * @param f annotated type factory
     * @return the AnnotatedTypeVariable from the declaration of {@code type} or {@code type} if no
     *     tree is found
     */
    private AnnotatedTypeVariable getTypeVariableFromDeclaration(
            AnnotatedTypeVariable type, AnnotatedTypeFactory f) {
        TypeVariable typeVar = type.getUnderlyingType();
        TypeParameterElement tpe = (TypeParameterElement) typeVar.asElement();
        Element elt = tpe.getGenericElement();
        if (elt instanceof TypeElement) {
            TypeElement typeElt = (TypeElement) elt;
            List<? extends TypeParameterElement> typeParameters = typeElt.getTypeParameters();
            int idx = typeParameters.indexOf(tpe);
            if (idx == -1) {
                idx = findIndex(typeParameters, tpe);
            }
            ClassTree cls = (ClassTree) f.declarationFromElement(typeElt);
            if (cls == null || cls.getTypeParameters().isEmpty()) {
                // The type parameters in the source tree were already erased. The element already
                // contains all necessary information and we can return that.
                return type.asUse();
            }

            // `forTypeVariable` is called for Identifier, MemberSelect and UnionType trees,
            // none of which are declarations.  But `cls.getTypeParameters()` returns a list
            // of type parameter declarations (`TypeParameterTree`), so this call
            // will return a declaration ATV.  So change it to a use.
            // The bounds of a type parameter of a class are in the header of the class.
            TypeElement outerScope = setScope(ElementUtils.strictEnclosingTypeElement(typeElt));
            try {
                return visitTypeParameter(cls.getTypeParameters().get(idx), f).asUse();
            } finally {
                setScope(outerScope);
            }
        } else if (elt instanceof ExecutableElement) {
            ExecutableElement exElt = (ExecutableElement) elt;
            List<? extends TypeParameterElement> typeParameters = exElt.getTypeParameters();
            int idx = typeParameters.indexOf(tpe);
            if (idx == -1) {
                idx = findIndex(typeParameters, tpe);
            }
            MethodTree meth = (MethodTree) f.declarationFromElement(exElt);
            if (meth == null) {
                // meth can be null when no source code was found for it.
                return type.asUse();
            }
            // This works the same as the case above.  Even though `meth` itself is not a
            // type declaration tree, the elements of `meth.getTypeParameters()` still are.
            AnnotatedTypeVariable result;
            TypeElement outerScope = setScope(ElementUtils.enclosingTypeElement(exElt));
            try {
                result = visitTypeParameter(meth.getTypeParameters().get(idx), f).shallowCopy();
            } finally {
                setScope(outerScope);
            }
            result.setDeclaration(false);
            return result;
        } else if (TypesUtils.isCapturedTypeVariable(typeVar)) {
            // Captured type variables can have a generic element (owner) that is
            // not an element at all, namely Symtab.noSymbol.
            return type.asUse();
        } else {
            throw new BugInCF("TypeFromTree.forTypeVariable: not a supported element: " + elt);
        }
    }

    /**
     * Finds the index of {@code type} in {@code typeParameters} using {@link
     * TypesUtils#areSame(TypeVariable, TypeVariable)} instead of {@link Object#equals(Object)}.
     *
     * @param typeParameters a list of type parameters
     * @param type a type parameter
     * @return the index of {@code type} in {@code typeParameters} using {@link
     *     TypesUtils#areSame(TypeVariable, TypeVariable)} or -1 if it does not exist
     */
    private int findIndex(
            List<? extends TypeParameterElement> typeParameters, TypeParameterElement type) {
        TypeVariable typeVariable = (TypeVariable) type.asType();

        for (int i = 0; i < typeParameters.size(); i++) {
            TypeVariable typeVariable1 = (TypeVariable) typeParameters.get(i).asType();
            if (TypesUtils.areSame(typeVariable1, typeVariable)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public AnnotatedTypeMirror visitIdentifier(IdentifierTree tree, AnnotatedTypeFactory f) {
        AnnotatedTypeMirror type = f.type(tree);

        if (type.getKind() == TypeKind.TYPEVAR) {
            return getTypeVariableFromDeclaration((AnnotatedTypeVariable) type, f);
        }
        adaptEnclosingTypeOfSimpleName(type, tree, f);
        refineEnclosingTypeVariableBounds(type, f);

        return type;
    }

    @Override
    public AnnotatedTypeMirror visitMemberSelect(MemberSelectTree tree, AnnotatedTypeFactory f) {
        AnnotatedTypeMirror type = f.type(tree);

        if (type.getKind() == TypeKind.TYPEVAR) {
            return getTypeVariableFromDeclaration((AnnotatedTypeVariable) type, f);
        }
        restoreWrittenEnclosingType(type, tree, f);
        refineEnclosingTypeVariableBounds(type, f);

        return type;
    }

    /**
     * Restores the annotations written on the type arguments of an explicitly-written enclosing
     * type of a qualified type, for example the {@code Outer<@Anno String>} part of {@code
     * Outer<@Anno String>.Inner}.
     *
     * <p>{@link AnnotatedTypeFactory#type(Tree)} derives the enclosing type from the underlying
     * javac type, whose enclosing type arguments carry defaulted annotations rather than the ones
     * written in the source. For a field or method parameter, {@code ElementAnnotationApplier}
     * later recovers the written annotations from the element, but a local-variable element does
     * not retain them and an extends/implements clause has no element at all, so for those
     * positions the written enclosing-argument annotation would otherwise be lost. This method
     * rebuilds the enclosing type from its own subtree (a {@link ParameterizedTypeTree}, a nested
     * {@link MemberSelectTree}, or an {@link AnnotatedTypeTree} around one of them), which visits
     * the written type-argument trees and so preserves their annotations, and transplants it onto
     * {@code type}. A simple-name qualifier, as {@code Inner} in {@code Inner.Deep<Integer>}, gets
     * the enclosing type of the class through which it was found (see {@link
     * #adaptEnclosingTypeOfSimpleName}); javac erases the type of {@code Inner.Deep} itself, as it
     * does for a generic class named without type arguments.
     *
     * <p>The tree may name a member class through a subclass of the class that declares it, as
     * {@code Outer<String>.Sub<@Anno String>.Inner} for an {@code Inner} that is declared in the
     * superclass {@code Super<B>} of {@code Outer<X>.Sub<B>}. The enclosing type of such a type is
     * a parameterization of the declaring class, {@code Super<@Anno String>}, which has other type
     * arguments and other enclosing types than the written qualifier. The written qualifier is then
     * viewed as the declaring class before it is transplanted.
     *
     * @param type the type produced for {@code tree}, side-effected in place
     * @param tree the member-select tree that {@code type} was produced from
     * @param f the annotated type factory
     */
    private void restoreWrittenEnclosingType(
            AnnotatedTypeMirror type, MemberSelectTree tree, AnnotatedTypeFactory f) {
        if (type.getKind() != TypeKind.DECLARED) {
            return;
        }
        AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) type;
        if (declaredType.getEnclosingType() == null) {
            return;
        }
        AnnotatedTypeMirror enclosing = visit(tree.getExpression(), f);
        if (enclosing != null && enclosing.getKind() == TypeKind.DECLARED) {
            AnnotatedDeclaredType writtenEnclosing = (AnnotatedDeclaredType) enclosing;
            AnnotatedDeclaredType declaringEnclosing = declaredType.getEnclosingType();
            if (!writtenEnclosing
                    .getUnderlyingType()
                    .asElement()
                    .equals(declaringEnclosing.getUnderlyingType().asElement())) {
                // The tree names an inherited member class through a subclass of the class that
                // declares it. A member class selected from a raw type is raw, as javac's type of
                // the tree is; keep it.
                if (TypesUtils.isRawOrMemberOfRaw(writtenEnclosing.getUnderlyingType())) {
                    return;
                }
                // Viewing the subclass as the declaring class needs the supertypes of the
                // subclass, whose header can name a member class through the subclass again, as
                // `Sub.Inner` in `class Sub extends Base<Sub.Inner>`. In such a nested visit, keep
                // javac's enclosing type: the annotations of the supertype that the outer visit
                // needs are those written in the header, not those of the nested occurrence.
                TypeElement subclass =
                        (TypeElement) writtenEnclosing.getUnderlyingType().asElement();
                List<AnnotatedTypeFactory> factories = viewingAsDeclaringClass.get(subclass);
                if (factories != null && factories.contains(f)) {
                    return;
                }
                if (factories == null) {
                    factories = new ArrayList<>(1);
                    viewingAsDeclaringClass.put(subclass, factories);
                }
                factories.add(f);
                try {
                    writtenEnclosing =
                            AnnotatedTypes.asSuper(f, writtenEnclosing, declaringEnclosing);
                } finally {
                    factories.remove(factories.size() - 1);
                    if (factories.isEmpty()) {
                        viewingAsDeclaringClass.remove(subclass);
                    }
                }
            }
            declaredType.setEnclosingType(writtenEnclosing);
        }
    }

    /**
     * Replaces the enclosing type of {@code type}, the type of a member class named by a simple
     * name, with the type of the class in which the name is found, viewed as the class that
     * declares the member. For {@code Inner} named in {@code class Sub extends Outer<@Anno
     * String>}, the enclosing type of javac's type {@code Outer<String>.Inner} has the defaulted
     * annotations of the type arguments, whereas {@code Sub} viewed as {@code Outer} is {@code
     * Outer<@Anno String>}.
     *
     * <p>The class in which the name is found is determined by {@link
     * ElementUtils#findClassWithMember} from the scope of the tree: {@link #scope} if set, or else
     * the innermost class whose body contains the tree. The enclosing type is only replaced if that
     * class is not the declaring class and its view as the declaring class is the same Java type as
     * javac's enclosing type, which it is not for a raw type.
     *
     * @param type the type of {@code tree}, side-effected in place
     * @param tree a tree whose type names a member class by a simple name
     * @param f the annotated type factory
     */
    private void adaptEnclosingTypeOfSimpleName(
            AnnotatedTypeMirror type, Tree tree, AnnotatedTypeFactory f) {
        if (type.getKind() != TypeKind.DECLARED) {
            return;
        }
        AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) type;
        AnnotatedDeclaredType enclosing = declaredType.getEnclosingType();
        if (enclosing == null || !TypesUtils.isParameterizedType(enclosing.getUnderlyingType())) {
            // Without type arguments, there are no annotations of type arguments to recover.
            return;
        }
        TypeElement lookupScope = scope != null ? scope : scopeFromPath(tree, f);
        if (lookupScope == null) {
            return;
        }
        TypeElement memberClass = (TypeElement) declaredType.getUnderlyingType().asElement();
        TypeElement found = ElementUtils.findClassWithMember(lookupScope, memberClass);
        if (found == null || found.equals(memberClass.getEnclosingElement())) {
            return;
        }
        DeclaredType enclosingJavaType = enclosing.getUnderlyingType();
        TypeMirror foundAsSuper =
                TypesUtils.asSuper(found.asType(), enclosingJavaType, f.getProcessingEnv());
        if (foundAsSuper != null
                && f.getProcessingEnv()
                        .getTypeUtils()
                        .isSameType(foundAsSuper, enclosingJavaType)) {
            declaredType.setEnclosingType(
                    AnnotatedTypes.asSuper(f, f.getAnnotatedType(found), enclosing));
        }
    }

    /**
     * Returns the class in whose body the simple names in {@code tree} are looked up: the innermost
     * class whose body contains {@code tree}, or, for a tree in the header of a class, the class
     * that encloses that class. Returns null if the path of {@code tree} is not known.
     *
     * @param tree a type tree
     * @param f the annotated type factory
     * @return the class in whose body the simple names in {@code tree} are looked up, or null
     */
    private static @Nullable TypeElement scopeFromPath(Tree tree, AnnotatedTypeFactory f) {
        TreePath path = f.getPath(tree);
        Tree child = tree;
        for (TreePath p = path == null ? null : path.getParentPath();
                p != null;
                p = p.getParentPath()) {
            Tree leaf = p.getLeaf();
            if (leaf instanceof ClassTree) {
                TypeElement classElt = TreeUtils.elementFromDeclaration((ClassTree) leaf);
                return ((ClassTree) leaf).getMembers().contains(child)
                        ? classElt
                        : ElementUtils.strictEnclosingTypeElement(classElt);
            }
            child = leaf;
        }
        return null;
    }

    /**
     * Refines the bounds of type-variable type arguments in the enclosing types of {@code type} to
     * the bounds written on their declaration, keeping the qualifiers written on the use.
     *
     * <p>The type produced by {@link AnnotatedTypeFactory#type(Tree)} for a nested type derives its
     * enclosing types from the underlying javac type, whose type-variable type arguments carry
     * defaulted bounds rather than the bounds written on the type-variable declaration. For a type
     * variable written directly (e.g., as a top-level type argument in a {@link
     * ParameterizedTypeTree}), {@link #getTypeVariableFromDeclaration} already restores the
     * declared bounds; this method does the same for type variables that appear only in an
     * enclosing type, which has no corresponding subtree to visit (e.g., the implicit {@code
     * Outer<XXX>} enclosing {@code Inner} in {@code class Sub extends Inner}).
     *
     * @param type a type whose enclosing types' type-variable arguments are refined in place
     * @param f the annotated type factory
     */
    private void refineEnclosingTypeVariableBounds(
            AnnotatedTypeMirror type, AnnotatedTypeFactory f) {
        if (type.getKind() != TypeKind.DECLARED) {
            return;
        }
        AnnotatedDeclaredType enclosing = ((AnnotatedDeclaredType) type).getEnclosingType();
        while (enclosing != null) {
            List<AnnotatedTypeMirror> typeArgs = enclosing.getTypeArguments();
            List<AnnotatedTypeMirror> refinedArgs = null;
            for (int i = 0; i < typeArgs.size(); i++) {
                AnnotatedTypeMirror arg = typeArgs.get(i);
                if (arg.getKind() == TypeKind.TYPEVAR) {
                    if (refinedArgs == null) {
                        refinedArgs = new ArrayList<>(typeArgs);
                    }
                    AnnotatedTypeVariable refined =
                            getTypeVariableFromDeclaration((AnnotatedTypeVariable) arg, f);
                    if (!arg.getAnnotations().isEmpty()) {
                        // Keep the qualifiers written on this use, as @Nullable in
                        // Flat<@Nullable T>.Inner, on a copy: the use from the declaration may be
                        // shared.
                        refined = refined.shallowCopy();
                        refined.replaceAnnotations(arg.getAnnotations());
                    }
                    refinedArgs.set(i, refined);
                }
            }
            if (refinedArgs != null) {
                enclosing.setTypeArguments(refinedArgs);
            }
            enclosing = enclosing.getEnclosingType();
        }
    }

    @Override
    public AnnotatedTypeMirror visitUnionType(UnionTypeTree tree, AnnotatedTypeFactory f) {
        AnnotatedTypeMirror type = f.type(tree);

        if (type.getKind() == TypeKind.TYPEVAR) {
            return getTypeVariableFromDeclaration((AnnotatedTypeVariable) type, f);
        }

        return type;
    }

    @Override
    public AnnotatedTypeMirror visitIntersectionType(
            IntersectionTypeTree tree, AnnotatedTypeFactory f) {
        // This method is only called for IntersectionTypes in casts.  There is no
        // IntersectionTypeTree
        // for a type variable bound that is an intersection.  See #visitTypeParameter.
        AnnotatedIntersectionType type = (AnnotatedIntersectionType) f.type(tree);
        List<AnnotatedTypeMirror> bounds =
                CollectionsPlume.mapList((Tree boundTree) -> visit(boundTree, f), tree.getBounds());
        type.setBounds(bounds);
        // Not summarized yet: a bound without a written qualifier gets the cast operand's
        // qualifier first. PropagationTreeAnnotator#visitTypeCast does that, then summarizes.
        return type;
    }
}
