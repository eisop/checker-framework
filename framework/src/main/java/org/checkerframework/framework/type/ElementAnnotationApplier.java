package org.checkerframework.framework.type;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.VariableTree;
import com.sun.tools.javac.code.Symbol;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.visitor.AnnotatedTypeScanner;
import org.checkerframework.framework.util.element.ClassTypeParamApplier;
import org.checkerframework.framework.util.element.ElementAnnotationUtil.UnexpectedAnnotationLocationException;
import org.checkerframework.framework.util.element.MethodApplier;
import org.checkerframework.framework.util.element.MethodTypeParamApplier;
import org.checkerframework.framework.util.element.ParamApplier;
import org.checkerframework.framework.util.element.SuperTypeApplier;
import org.checkerframework.framework.util.element.TypeDeclarationApplier;
import org.checkerframework.framework.util.element.TypeVarUseApplier;
import org.checkerframework.framework.util.element.VariableApplier;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreeUtils;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.element.VariableElement;

/**
 * Utility methods for adding the annotations that are stored in an Element to the type that
 * represents that element (or a use of that Element).
 *
 * <p>In a way, this class is a hack: the Type representation for the Elements should contain all
 * annotations that we want. However, due to <a
 * href="https://mail.openjdk.org/pipermail/type-annotations-dev/2013-December/001449.html">javac
 * bugs</a> decoding the type annotations from the Element is necessary.
 *
 * <p>Even once these bugs are fixed, this class might be useful: in TypesIntoElements it is easy to
 * add additional annotations to the element and have them stored in the bytecode by the compiler.
 * It would be more work (and might not work in the end) to instead modify the Type directly. The
 * interaction between TypeFromElement and TypesIntoElements allows us to write the defaulted
 * annotations into the Element and have them read later by other parts.
 */
public final class ElementAnnotationApplier {

    /** Do not instantiate. */
    private ElementAnnotationApplier() {
        throw new AssertionError("Class ElementAnnotationApplier cannot be instantiated.");
    }

    /**
     * Add all of the relevant annotations stored in Element to type. This includes both top-level
     * primary annotations and nested annotations. For the most part the TypeAnnotationPosition of
     * the element annotations are used to locate the annotation in the right AnnotatedTypeMirror
     * location though the individual applier classes may have special rules (such as those for
     * upper and lower bounds and intersections).
     *
     * <p>Note: Element annotations come from two sources.
     *
     * <ol>
     *   <li>Annotations found on elements may represent those in source code or bytecode; these are
     *       added to the element by the compiler.
     *   <li>The annotations may also represent those that were inferred or defaulted by the Checker
     *       Framework after a previous call to this method. The Checker Framework will store any
     *       annotations on declarations back into the elements that represent them (see {@link
     *       org.checkerframework.framework.type.TypesIntoElements}). Subsequent, calls to apply
     *       will encounter these annotations on the provided element.
     * </ol>
     *
     * Note: This is not the ONLY place that annotations are explicitly added to types. See {@link
     * org.checkerframework.framework.type.TypeFromTree}.
     *
     * @param type the type to which we wish to apply the element's annotations
     * @param element an element that possibly contains annotations
     * @param typeFactory the typeFactory used to create the given type
     */
    public static void apply(
            AnnotatedTypeMirror type, Element element, AnnotatedTypeFactory typeFactory) {
        try {
            applyInternal(type, element, typeFactory);
        } catch (UnexpectedAnnotationLocationException e) {
            reportInvalidLocation(element, typeFactory);
        }
        if (type instanceof AnnotatedExecutableType && element instanceof ExecutableElement) {
            TypeFromMemberVisitor.useTypesFromTreesForMemberClassesThroughSubclasses(
                    (AnnotatedExecutableType) type, (ExecutableElement) element, typeFactory);
        }
        // Also copy annotations from type parameters to their uses. Borrow a pooled scanner rather
        // than allocating one per call; see pooledTypeVarAnnotator.
        TypeVarAnnotator typeVarAnnotator = pooledTypeVarAnnotator.getAndSet(null);
        if (typeVarAnnotator == null) {
            typeVarAnnotator = new TypeVarAnnotator();
        }
        try {
            typeVarAnnotator.visit(type, typeFactory);
        } finally {
            // Do not keep the visited types, and so the type factory, in memory.
            typeVarAnnotator.reset();
            pooledTypeVarAnnotator.set(typeVarAnnotator);
        }
    }

    /**
     * A reusable {@link TypeVarAnnotator}, parked between uses to avoid allocating one on every
     * {@link #apply} call. {@code TypeVarAnnotator} is stateless apart from the scanner's {@code
     * visitedNodes} (a lazily-allocated {@link java.util.IdentityHashMap}), which {@link
     * AnnotatedTypeScanner#visit} resets, so one instance is reusable.
     *
     * <p>An {@link AtomicReference} rather than a plain field because {@link #apply} is {@code
     * static} and therefore shared across factories and threads (the Gradle daemon and language
     * server run analyses concurrently in long-lived JVMs). {@code getAndSet(null)} hands the
     * single parked instance to exactly one borrower; a concurrent borrower -- or a re-entrant one,
     * since {@code TypeVarAnnotator.visitTypeVariable} calls back into {@link #applyInternal} --
     * sees {@code null} and allocates its own scanner. Correctness therefore never depends on
     * single-threaded or non-re-entrant use; the pool only removes the allocation in the common
     * case.
     */
    private static final AtomicReference<TypeVarAnnotator> pooledTypeVarAnnotator =
            new AtomicReference<>();

    /**
     * Issues an "invalid.annotation.location.bytecode" warning.
     *
     * @param element the element
     * @param typeFactory the type factory
     */
    private static void reportInvalidLocation(Element element, AnnotatedTypeFactory typeFactory) {
        Element report = element;
        if (element.getEnclosingElement().getKind() == ElementKind.METHOD) {
            report = element.getEnclosingElement();
        }
        // There's a bug in Java 8 compiler that creates bad bytecode such that an
        // annotation on a lambda parameter is applied to a method parameter. (This bug has
        // been fixed in Java 9.) If this happens, then the location could refer to a
        // location, such as a type argument, that doesn't exist. Since Java 8 bytecode
        // might be on the classpath, catch this exception and ignore the type.
        // TODO: Issue an error if this annotation is from Java 9+ bytecode.
        if (!typeFactory.checker.getBooleanOption("ignoreInvalidAnnotationLocations")) {
            typeFactory.checker.reportWarning(
                    element,
                    "invalid.annotation.location.bytecode",
                    ElementUtils.getQualifiedName(report));
        }
    }

    /** Same as apply except that annotations aren't copied from type parameter declarations. */
    private static void applyInternal(
            final AnnotatedTypeMirror type, Element element, AnnotatedTypeFactory typeFactory)
            throws UnexpectedAnnotationLocationException {
        if (element == null) {
            throw new BugInCF("ElementAnnotationUtil.apply: element cannot be null");
        } else if (TypeVarUseApplier.accepts(type, element)) {
            TypeVarUseApplier.apply(type, element, typeFactory);
        } else if (VariableApplier.accepts(type, element)) {
            if (!ElementUtils.isLocalVariable(element)) {
                // For local variables we have the source code,
                // so there is no need to look at the Element.
                // This is needed to avoid a bug in the JDK:
                // https://github.com/eisop/checker-framework/issues/14
                VariableApplier.apply(type, element);
            }
        } else if (MethodApplier.accepts(type, element)) {
            MethodApplier.apply(type, element, typeFactory);
        } else if (TypeDeclarationApplier.accepts(type, element)) {
            TypeDeclarationApplier.apply(type, element, typeFactory);
        } else if (ClassTypeParamApplier.accepts(type, element)) {
            ClassTypeParamApplier.apply((AnnotatedTypeVariable) type, element, typeFactory);
            useBoundsFromTree((AnnotatedTypeVariable) type, element, typeFactory);
        } else if (MethodTypeParamApplier.accepts(type, element)) {
            MethodTypeParamApplier.apply((AnnotatedTypeVariable) type, element, typeFactory);
            useBoundsFromTree((AnnotatedTypeVariable) type, element, typeFactory);
        } else if (ParamApplier.accepts(type, element)) {
            ParamApplier.apply(type, (VariableElement) element, typeFactory);
        } else if (isCaptureConvertedTypeVar(element)) {
            // Types resulting from capture conversion cannot have explicit annotations
        } else if (ElementUtils.isBindingVariable(element)) {
            // TODO: verify that there are no type use annotations that would need decoding
        } else {
            throw new BugInCF(
                    "ElementAnnotationUtil.apply: illegal argument: "
                            + element
                            + " ["
                            + element.getKind()
                            + "]"
                            + " with type "
                            + type);
        }
    }

    /**
     * Annotate the list of supertypes using the annotations on the TypeElement representing a class
     * or interface.
     *
     * @param supertypes types representing supertype declarations of TypeElement
     * @param subtypeElement an element representing the declaration of the class which is a subtype
     *     of supertypes
     */
    public static void annotateSupers(
            List<AnnotatedDeclaredType> supertypes, TypeElement subtypeElement) {
        try {
            SuperTypeApplier.annotateSupers(supertypes, subtypeElement);
        } catch (UnexpectedAnnotationLocationException e) {
            reportInvalidLocation(subtypeElement, supertypes.get(0).atypeFactory);
        }
    }

    /**
     * Returns true if {@code element} is declared in source code with a type that names a member
     * class through a subclass of the class that declares it: for a method, its return type; for a
     * parameter, its type; for a type parameter, one of its bounds. javac writes the positions of
     * the type annotations of such a declaration within the written type, which the type of the
     * element does not have, so the appliers do not apply them. Such a type is taken from its tree
     * instead, by {@link TypeFromMemberVisitor} and by {@link #apply}. See {@link
     * TreeUtils#containsInnerClassNamedThroughSubclass}.
     *
     * @param element a method, parameter, or type parameter
     * @param atypeFactory the type factory
     * @return true if {@code element} is declared in source code with a type that names a member
     *     class through a subclass of the class that declares it
     */
    public static boolean containsInnerClassNamedThroughSubclass(
            Element element, AnnotatedTypeFactory atypeFactory) {
        if (!ElementUtils.isElementFromSourceCode(element)) {
            return false;
        }
        switch (element.getKind()) {
            case METHOD:
            case CONSTRUCTOR:
                return TreeUtils.containsInnerClassNamedThroughSubclass(
                        getReturnTypeTree((ExecutableElement) element, atypeFactory),
                        lookupScope(element));
            case PARAMETER:
                Tree decl = atypeFactory.declarationFromElement(element);
                return decl instanceof VariableTree
                        && TreeUtils.containsInnerClassNamedThroughSubclass(
                                ((VariableTree) decl).getType(), lookupScope(element));
            case TYPE_PARAMETER:
                return boundContainsInnerClassNamedThroughSubclass(
                        getTypeParameterTree((TypeParameterElement) element, atypeFactory),
                        lookupScope(element));
            default:
                return false;
        }
    }

    /**
     * Returns the class in whose body the simple names in the type of the declaration of {@code
     * element} are looked up: the class that encloses it, or for a type parameter of a class, the
     * class that encloses that class, as the members of a class are not in scope in its header.
     *
     * @param element a method, parameter, variable, or type parameter
     * @return the class in whose body the simple names in its type are looked up, or null
     */
    private static @Nullable TypeElement lookupScope(Element element) {
        Element enclosing = element.getEnclosingElement();
        if (element.getKind() == ElementKind.TYPE_PARAMETER && enclosing instanceof TypeElement) {
            return ElementUtils.strictEnclosingTypeElement(enclosing);
        }
        return ElementUtils.enclosingTypeElement(element);
    }

    /**
     * If the type parameter {@code element} is declared in source code with a bound that names a
     * member class through a subclass of the class that declares it, gives the upper bound of
     * {@code type} the annotations of the bound in the tree. The type-parameter appliers do not
     * apply the type annotations of such a bound from the element, as javac writes their positions
     * within the written type; see {@link TreeUtils#containsInnerClassNamedThroughSubclass}.
     *
     * @param type the type of the declaration of {@code element}, side-effected
     * @param element a type parameter
     * @param typeFactory the type factory
     */
    private static void useBoundsFromTree(
            AnnotatedTypeVariable type, Element element, AnnotatedTypeFactory typeFactory) {
        TypeParameterTree tree = getTypeParameterTree((TypeParameterElement) element, typeFactory);
        TypeElement scope = lookupScope(element);
        if (!boundContainsInnerClassNamedThroughSubclass(tree, scope)) {
            return;
        }
        Set<TypeParameterTree> inProgress = boundsFromTreeInProgress.get();
        // Building the type of the tree initializes the bounds of a use of the type parameter,
        // which comes back here.
        if (!inProgress.add(tree)) {
            return;
        }
        try {
            AnnotatedTypeVariable fromTree =
                    (AnnotatedTypeVariable) TypeFromTree.fromTypeTree(typeFactory, tree, scope);
            typeFactory.replaceAnnotations(fromTree.getUpperBound(), type.getUpperBound());
        } finally {
            inProgress.remove(tree);
        }
    }

    /**
     * The type parameters for which {@link #useBoundsFromTree} is building the type of the tree.
     * Thread-local, as {@link #apply} is static and shared across factories and threads.
     */
    private static final ThreadLocal<Set<TypeParameterTree>> boundsFromTreeInProgress =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));

    /**
     * Returns true if a bound of the type parameter {@code tree} names a member class through a
     * subclass of the class that declares it.
     *
     * @param tree a type parameter, or null
     * @param scope the class in which the names in the bounds are looked up, or null if unknown
     * @return true if a bound of {@code tree} names a member class through a subclass of the class
     *     that declares it
     * @see TreeUtils#containsInnerClassNamedThroughSubclass
     */
    private static boolean boundContainsInnerClassNamedThroughSubclass(
            @Nullable TypeParameterTree tree, @Nullable TypeElement scope) {
        if (tree == null) {
            return false;
        }
        for (Tree bound : tree.getBounds()) {
            if (TreeUtils.containsInnerClassNamedThroughSubclass(bound, scope)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the tree of a type parameter declared in source code. {@link
     * AnnotatedTypeFactory#declarationFromElement} does not find the trees of type parameters, so
     * this looks it up in the tree of the class or method that declares it.
     *
     * @param element a type parameter
     * @param atypeFactory the type factory
     * @return the tree of {@code element}, or null if it is not declared in source code or its tree
     *     is not available
     */
    private static @Nullable TypeParameterTree getTypeParameterTree(
            TypeParameterElement element, AnnotatedTypeFactory atypeFactory) {
        if (!ElementUtils.isElementFromSourceCode(element)) {
            return null;
        }
        Element owner = element.getGenericElement();
        Tree ownerTree = atypeFactory.declarationFromElement(owner);
        List<? extends TypeParameterTree> trees;
        List<? extends TypeParameterElement> elements;
        if (ownerTree instanceof ClassTree && owner instanceof TypeElement) {
            trees = ((ClassTree) ownerTree).getTypeParameters();
            elements = ((TypeElement) owner).getTypeParameters();
        } else if (ownerTree instanceof MethodTree && owner instanceof ExecutableElement) {
            trees = ((MethodTree) ownerTree).getTypeParameters();
            elements = ((ExecutableElement) owner).getTypeParameters();
        } else {
            return null;
        }
        int index = elements.indexOf(element);
        return index >= 0 && index < trees.size() ? trees.get(index) : null;
    }

    /**
     * Returns the tree of the return type of a method declared in source code. For an accessor of a
     * record component that the compiler generates, this is the type tree of the record component,
     * as the compiler generates the accessor without a tree.
     *
     * @param method a method
     * @param atypeFactory the type factory
     * @return the tree of the return type of {@code method}, or null if {@code method} is not
     *     declared in source code or has no return type tree
     */
    /*package-private*/ static @Nullable Tree getReturnTypeTree(
            ExecutableElement method, AnnotatedTypeFactory atypeFactory) {
        Tree decl = getReturnTypeDeclaration(method, atypeFactory);
        if (decl instanceof MethodTree) {
            return ((MethodTree) decl).getReturnType();
        } else if (decl instanceof VariableTree) {
            return ((VariableTree) decl).getType();
        } else {
            return null;
        }
    }

    /**
     * Returns the declaration whose type tree and modifiers give the return type of a method
     * declared in source code: the tree of the method or, for an accessor of a record component
     * that the compiler generates without a tree, the tree of the record component.
     *
     * @param method a method
     * @param atypeFactory the type factory
     * @return a {@link MethodTree} or {@link VariableTree}, or null if {@code method} is not
     *     declared in source code or its tree is not available
     */
    /*package-private*/ static @Nullable Tree getReturnTypeDeclaration(
            ExecutableElement method, AnnotatedTypeFactory atypeFactory) {
        if (!ElementUtils.isElementFromSourceCode(method)) {
            return null;
        }
        if (ElementUtils.isRecordAccessor(method)
                && ElementUtils.isAutoGeneratedRecordMember(method)) {
            Tree recordTree = atypeFactory.declarationFromElement(method.getEnclosingElement());
            if (recordTree instanceof ClassTree) {
                for (Tree member : ((ClassTree) recordTree).getMembers()) {
                    if (member instanceof VariableTree
                            && ((VariableTree) member).getName() == method.getSimpleName()) {
                        return member;
                    }
                }
            }
            return null;
        }
        Tree decl = atypeFactory.declarationFromElement(method);
        return decl instanceof MethodTree ? decl : null;
    }

    /**
     * Helper method to get the lambda tree for ParamApplier. Ideally, this method would be located
     * in ElementAnnotationUtil but since AnnotatedTypeFactory.declarationFromElement is protected,
     * it has been placed here.
     *
     * @param varEle the element that may represent a lambda's parameter
     * @return a LambdaExpressionTree if the varEle represents a parameter in a lambda expression,
     *     otherwise null
     */
    public static @Nullable Pair<VariableTree, LambdaExpressionTree> getParamAndLambdaTree(
            VariableElement varEle, AnnotatedTypeFactory typeFactory) {
        VariableTree paramDecl = (VariableTree) typeFactory.declarationFromElement(varEle);

        if (paramDecl != null) {
            Tree parentTree = typeFactory.getPath(paramDecl).getParentPath().getLeaf();
            if (parentTree instanceof LambdaExpressionTree) {
                return Pair.of(paramDecl, (LambdaExpressionTree) parentTree);
            }
        }

        return null;
    }

    /**
     * Was the type passed in generated by capture conversion.
     *
     * @param element the element which type represents
     * @return true if type was generated via capture conversion false otherwise
     */
    private static boolean isCaptureConvertedTypeVar(Element element) {
        Element enclosure = element.getEnclosingElement();
        return (((Symbol) enclosure).kind == com.sun.tools.javac.code.Kinds.Kind.NIL);
    }

    /**
     * Annotates a use of a type variable with the annotations written explicitly on the type
     * parameter declaration and its bounds, in the declaration's element or in an annotation file.
     * If an annotation file declares the type parameter, it takes precedence over the element, as
     * in {@link AnnotatedTypeFactory#fromElement}, and its bounds' annotations are copied to the
     * use's bounds. A use with a primary annotation, or whose upper bound is already annotated, is
     * left as is.
     *
     * @param type a use of a type variable; side-effected by this method
     * @param factory the type factory that created {@code type}
     */
    /*package-private*/ static void annotateTypeVariableUse(
            AnnotatedTypeVariable type, AnnotatedTypeFactory factory) {
        TypeParameterElement tpelt = (TypeParameterElement) type.getUnderlyingType().asElement();

        if (!type.getAnnotationsField().isEmpty()
                || tpelt.getEnclosingElement().getKind() == ElementKind.TYPE_PARAMETER
                || !type.getUpperBound().getAnnotationsField().isEmpty()) {
            return;
        }
        // The types created while a file is parsed get their annotations from the parser, and
        // asking for the file's type of the declaration would start parsing it again.
        AnnotatedTypeMirror declaration =
                factory.stubTypes == null || factory.stubTypes.isParsing()
                        ? null
                        : factory.stubTypes.getAnnotatedTypeMirror(tpelt);
        if (declaration instanceof AnnotatedTypeVariable) {
            // Read the bounds without initializing them: a bound the file did not annotate may be
            // uninitialized, and initializing it would come back here.
            AnnotatedTypeVariable declared = (AnnotatedTypeVariable) declaration;
            if (declared.getUpperBoundField() != null) {
                factory.replaceAnnotations(declared.getUpperBoundField(), type.getUpperBound());
            }
            if (declared.getLowerBoundField() != null) {
                factory.replaceAnnotations(declared.getLowerBoundField(), type.getLowerBound());
            }
            return;
        }
        try {
            applyInternal(type, tpelt, factory);
        } catch (UnexpectedAnnotationLocationException e) {
            // This may be the second call to applyInternal on this type and element, so any
            // errors were already reported by the first call. (See the uses of this method.)
        }
    }

    /**
     * Annotates uses of type variables with annotation written explicitly on the type parameter
     * declaration and/or its upper bound. See {@link #annotateTypeVariableUse}.
     */
    private static class TypeVarAnnotator extends AnnotatedTypeScanner<Void, AnnotatedTypeFactory> {
        /** Creates a new TypeVarAnnotator. */
        private TypeVarAnnotator() {}

        @Override
        public Void visitTypeVariable(AnnotatedTypeVariable type, AnnotatedTypeFactory factory) {
            if (type.getUpperBoundField() == null && type.annotatesBoundsFromDeclaration()) {
                // Initializing the bounds annotates them.
                type.getUpperBound();
            } else {
                annotateTypeVariableUse(type, factory);
            }
            return super.visitTypeVariable(type, factory);
        }
    }
}
