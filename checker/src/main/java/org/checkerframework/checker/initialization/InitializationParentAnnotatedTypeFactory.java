package org.checkerframework.checker.initialization;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberReferenceTree.ReferenceMode;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.tree.JCTree;

import org.checkerframework.checker.initialization.qual.FBCBottom;
import org.checkerframework.checker.initialization.qual.Initialized;
import org.checkerframework.checker.initialization.qual.NotOnlyInitialized;
import org.checkerframework.checker.initialization.qual.PolyInitialized;
import org.checkerframework.checker.initialization.qual.UnderInitialization;
import org.checkerframework.checker.initialization.qual.UnknownInitialization;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.framework.flow.CFAbstractAnalysis;
import org.checkerframework.framework.flow.CFAbstractStore;
import org.checkerframework.framework.flow.CFValue;
import org.checkerframework.framework.qual.Unused;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.type.MostlyNoElementQualifierHierarchy;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.treeannotator.ListTreeAnnotator;
import org.checkerframework.framework.type.treeannotator.LiteralTreeAnnotator;
import org.checkerframework.framework.type.treeannotator.PropagationTreeAnnotator;
import org.checkerframework.framework.type.treeannotator.TreeAnnotator;
import org.checkerframework.framework.type.typeannotator.ListTypeAnnotator;
import org.checkerframework.framework.type.typeannotator.TypeAnnotator;
import org.checkerframework.framework.util.QualifierKind;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.SwitchExpressionScanner.FunctionalSwitchExpressionScanner;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.MapsP;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.Name;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Types;

/**
 * Superclass for {@link InitializationFieldAccessAnnotatedTypeFactory} and {@link
 * InitializationAnnotatedTypeFactory} to contain common functionality.
 */
public abstract class InitializationParentAnnotatedTypeFactory
        extends GenericAnnotatedTypeFactory<
                CFValue, InitializationStore, InitializationTransfer, InitializationAnalysis> {

    /** {@link UnknownInitialization}. */
    protected final AnnotationMirror UNKNOWN_INITIALIZATION;

    /** {@link Initialized}. */
    protected final AnnotationMirror INITIALIZED;

    /** {@link UnderInitialization} or null. */
    protected final AnnotationMirror UNDER_INITALIZATION;

    /** {@link NotOnlyInitialized} or null. */
    protected final AnnotationMirror NOT_ONLY_INITIALIZED;

    /**
     * {@link PolyInitialized}, or null if it is not on the compilation classpath. It is missing
     * when the classpath has a checker-qual artifact other than EISOP's; then the checker runs
     * without a polymorphic initialization qualifier.
     */
    protected final @Nullable AnnotationMirror POLY_INITIALIZED;

    /** {@link FBCBottom}. */
    protected final AnnotationMirror FBCBOTTOM;

    /** The java.lang.Object type. */
    protected final TypeMirror objectTypeMirror;

    /** The Unused.when field/element. */
    protected final ExecutableElement unusedWhenElement;

    /** The UnderInitialization.value field/element. */
    protected final ExecutableElement underInitializationValueElement;

    /** The UnknownInitialization.value field/element. */
    protected final ExecutableElement unknownInitializationValueElement;

    /** The value of the assumeInitialized option. */
    protected final boolean assumeInitialized;

    /** Cached @UnderInitialization annotation for Object.class. */
    protected final AnnotationMirror underInitializationObjectAnnotation;

    /**
     * Cache for @UnderInitialization annotations. This always caches UnderInitialization
     * annotations regardless of the {@code shouldCache} value.
     */
    @SuppressWarnings("this-escape")
    private final Map<TypeMirror, AnnotationMirror> underInitializationAnnotationCache =
            MapsP.createLruCache(getCacheSize());

    /**
     * Cache for {@link #areAllFieldsInitializedOnly(ClassTree)}, whose result depends only on the
     * field declarations of the class. Cleared for each compilation unit in {@link
     * #setRoot(CompilationUnitTree)}.
     */
    private final IdentityHashMap<ClassTree, Boolean> allFieldsInitializedOnlyCache =
            new IdentityHashMap<>();

    /**
     * Cache for {@link #getInstanceFields(ClassTree)}. Cleared for each compilation unit in {@link
     * #setRoot(CompilationUnitTree)}.
     */
    private final IdentityHashMap<ClassTree, List<VariableTree>> instanceFieldsCache =
            new IdentityHashMap<>();

    /**
     * Cache for {@link #getStaticFields(ClassTree)}. Cleared for each compilation unit in {@link
     * #setRoot(CompilationUnitTree)}.
     */
    private final IdentityHashMap<ClassTree, List<VariableTree>> staticFieldsCache =
            new IdentityHashMap<>();

    /**
     * Create a new InitializationParentAnnotatedTypeFactory.
     *
     * <p>Don't forget to call {@link #postInit()} in the concrete subclass.
     *
     * @param checker the checker to which the new type factory belongs
     */
    @SuppressWarnings("this-escape")
    public InitializationParentAnnotatedTypeFactory(BaseTypeChecker checker) {
        super(checker, true);

        UNKNOWN_INITIALIZATION = AnnotationBuilder.fromClass(elements, UnknownInitialization.class);
        INITIALIZED = AnnotationBuilder.fromClass(elements, Initialized.class);
        UNDER_INITALIZATION = AnnotationBuilder.fromClass(elements, UnderInitialization.class);
        NOT_ONLY_INITIALIZED = AnnotationBuilder.fromClass(elements, NotOnlyInitialized.class);
        POLY_INITIALIZED =
                AnnotationBuilder.fromName(elements, PolyInitialized.class.getCanonicalName());
        FBCBOTTOM = AnnotationBuilder.fromClass(elements, FBCBottom.class);

        objectTypeMirror =
                processingEnv.getElementUtils().getTypeElement("java.lang.Object").asType();
        underInitializationObjectAnnotation = createUnderInitializationAnnotation(objectTypeMirror);
        unusedWhenElement = TreeUtils.getMethod(Unused.class, "when", 0, processingEnv);
        underInitializationValueElement =
                TreeUtils.getMethod(UnderInitialization.class, "value", 0, processingEnv);
        unknownInitializationValueElement =
                TreeUtils.getMethod(UnknownInitialization.class, "value", 0, processingEnv);

        assumeInitialized = checker.hasOption("assumeInitialized");
    }

    @Override
    public void setRoot(@Nullable CompilationUnitTree root) {
        super.setRoot(root);
        allFieldsInitializedOnlyCache.clear();
        instanceFieldsCache.clear();
        staticFieldsCache.clear();
    }

    @Override
    public void postAsMemberOf(
            AnnotatedTypeMirror type, AnnotatedTypeMirror owner, Element element) {
        super.postAsMemberOf(type, owner, element);

        if (element.getKind().isField()) {
            // Cheap gates: skip expensive getDeclAnnotations / getAnnotatedType in the
            // common case where the receiver is fully initialized (or the field is a
            // primitive). computeFieldAccessInitializationType would no-op anyway.
            if (TypesUtils.isPrimitive(type.getUnderlyingType())) {
                return;
            }
            if (!isUnknownInitialization(owner) && !isUnderInitialization(owner)) {
                return;
            }
            adaptFieldAccessInitializationType(type, owner, element);
        }
    }

    /**
     * Fetches the declared and inferred annotations for {@code field} and adapts {@code type} to
     * {@code owner} via {@link #computeFieldAccessInitializationType}. Shared by {@link
     * #postAsMemberOf} (for an explicit or implicit field access) and {@link
     * #getAnnotatedTypeLhs(Tree)} (for a field declaration's initializer target).
     *
     * @param type type of the field access or declaration; is side-effected by this method
     * @param owner the receiver's initialization type
     * @param field the field element
     */
    private void adaptFieldAccessInitializationType(
            AnnotatedTypeMirror type, AnnotatedTypeMirror owner, Element field) {
        Collection<? extends AnnotationMirror> declaredFieldAnnotations = getDeclAnnotations(field);
        AnnotatedTypeMirror fieldAnnotations = getAnnotatedType(field);
        computeFieldAccessInitializationType(
                type, declaredFieldAnnotations, owner, fieldAnnotations);
    }

    /**
     * Adapts the initialization type of a field access (implicit or explicit) based on the receiver
     * type and the declared annotations for the field.
     *
     * <p>To adapt the type in the target checker's hierarchy, see the {@link
     * InitializationFieldAccessTreeAnnotator} instead.
     *
     * @param type type of the field access expression
     * @param declaredFieldAnnotations declared annotations on the field
     * @param receiverType inferred annotations of the receiver
     * @param fieldType inferred annotations of the field
     */
    private void computeFieldAccessInitializationType(
            AnnotatedTypeMirror type,
            Collection<? extends AnnotationMirror> declaredFieldAnnotations,
            AnnotatedTypeMirror receiverType,
            AnnotatedTypeMirror fieldType) {
        // Primitive values have no fields and are thus always @Initialized.
        if (TypesUtils.isPrimitive(type.getUnderlyingType())) {
            return;
        }
        // not necessary if there is an explicit UnknownInitialization
        // annotation on the field
        if (AnnotationUtils.containsSameByName(
                fieldType.getAnnotations(), UNKNOWN_INITIALIZATION)) {
            return;
        }

        if (isUnknownInitialization(receiverType) || isUnderInitialization(receiverType)) {
            if (AnnotationUtils.containsSame(declaredFieldAnnotations, NOT_ONLY_INITIALIZED)) {
                // A field declared @NotOnlyInitialized with an uninitialized receiver has
                // @UnknownInitialization.
                type.replaceAnnotation(UNKNOWN_INITIALIZATION);
            } else {
                // A field declared not-@NotOnlyInitialized with an uninitialized receiver is
                // @Initialized.
                type.replaceAnnotation(INITIALIZED);
            }
        }
    }

    /**
     * Adapts the type of a field declaration's initializer target to the enclosing (possibly
     * under-initialization) receiver, just as {@link #postAsMemberOf} already does for an explicit
     * or implicit field access such as {@code this.f = ...} or {@code f = ...}.
     *
     * <p>Only a {@link VariableTree} (a field declaration, e.g. {@code Object f = this;}) needs
     * this special case. Every other left-hand-side tree kind that {@link
     * GenericAnnotatedTypeFactory#getAnnotatedTypeLhs(Tree)} handles (an {@code IdentifierTree} or
     * {@code MemberSelectTree} referring to a field) is a genuine member-access expression, so its
     * type already comes from {@link #getAnnotatedType(Tree)}, which resolves the field "as a
     * member of" the receiver via {@link
     * org.checkerframework.framework.util.AnnotatedTypes#asMemberOf} and therefore already goes
     * through {@link #postAsMemberOf}. A field declaration's initializer, however, is not a
     * member-access expression -- it has no receiver subtree to resolve -- so {@code
     * asMemberOf}/{@code postAsMemberOf} is never invoked for it, and without this override the
     * initializer would be checked against the field's plain declared type instead of the
     * receiver-adapted one.
     *
     * @param lhsTree left-hand side of an assignment
     * @return the type of {@code lhsTree}, adapted to the enclosing receiver when {@code lhsTree}
     *     is a non-static field declaration
     */
    @Override
    public AnnotatedTypeMirror getAnnotatedTypeLhs(Tree lhsTree) {
        AnnotatedTypeMirror res = super.getAnnotatedTypeLhs(lhsTree);
        if (lhsTree instanceof VariableTree) {
            VariableTree varTree = (VariableTree) lhsTree;
            VariableElement field = TreeUtils.elementFromDeclaration(varTree);
            if (field.getKind().isField() && !ElementUtils.isStatic(field)) {
                Tree receiverContext =
                        varTree.getInitializer() != null ? varTree.getInitializer() : varTree;
                AnnotatedTypeMirror receiverType = getSelfType(receiverContext);
                if (receiverType != null
                        && (isUnknownInitialization(receiverType)
                                || isUnderInitialization(receiverType))) {
                    res = res.deepCopy();
                    adaptFieldAccessInitializationType(res, receiverType, field);
                }
            }
        }
        return res;
    }

    @Override
    protected Set<Class<? extends Annotation>> createSupportedTypeQualifiers() {
        Set<Class<? extends Annotation>> result = new HashSet<>();
        result.add(UnknownInitialization.class);
        result.add(UnderInitialization.class);
        result.add(Initialized.class);
        result.add(FBCBottom.class);
        if (POLY_INITIALIZED != null) {
            result.add(PolyInitialized.class);
        }
        return result;
    }

    @Override
    public InitializationTransfer createFlowTransferFunction(
            CFAbstractAnalysis<CFValue, InitializationStore, InitializationTransfer> analysis) {
        return new InitializationTransfer((InitializationAnalysis) analysis);
    }

    /**
     * Returns {@code true}. Initialization cannot be undone, i.e., an @Initialized object always
     * stays @Initialized, an @UnderInitialization(A) object always stays @UnderInitialization(A)
     * (though it may additionally become @Initialized), etc.
     */
    @Override
    public boolean isImmutable(TypeMirror type) {
        return true;
    }

    /**
     * Creates a {@link UnderInitialization} annotation with the given type as its type frame
     * argument.
     *
     * @param typeFrame the type down to which some value has been initialized
     * @return an {@link UnderInitialization} annotation with the given argument
     */
    public AnnotationMirror createUnderInitializationAnnotation(TypeMirror typeFrame) {
        assert typeFrame != null;
        AnnotationMirror cachedAnnotation = underInitializationAnnotationCache.get(typeFrame);
        if (cachedAnnotation != null) {
            return cachedAnnotation;
        }
        AnnotationBuilder builder = new AnnotationBuilder(processingEnv, UnderInitialization.class);
        builder.setValue("value", typeFrame);
        AnnotationMirror annotation = builder.build();
        underInitializationAnnotationCache.put(typeFrame, annotation);
        return annotation;
    }

    @Override
    public @Nullable AnnotatedDeclaredType getSelfType(Tree tree) {
        AnnotatedDeclaredType selfType = super.getSelfType(tree);

        if (assumeInitialized || selfType == null) {
            return selfType;
        }

        // The loop below mutates the self type and its enclosing types
        // (setSelfTypeInInitializationCode), so copy first: super.getSelfType may return a shared,
        // immutable type from a cache.
        selfType = selfType.deepCopy();

        TreePath path = getPath(tree);
        AnnotatedDeclaredType enclosing = selfType;
        while (path != null && enclosing != null) {
            TreePath topLevelMemberPath = findTopLevelClassMemberForTree(path);
            if (topLevelMemberPath != null && topLevelMemberPath.getLeaf() != null) {
                Tree topLevelMember = topLevelMemberPath.getLeaf();
                if (!(topLevelMember instanceof MethodTree)
                        || TreeUtils.isConstructor((MethodTree) topLevelMember)) {
                    setSelfTypeInInitializationCode(tree, enclosing, topLevelMemberPath);
                }
                path = topLevelMemberPath.getParentPath();
                enclosing = enclosing.getEnclosingType();
            } else {
                break;
            }
        }

        return selfType;
    }

    /**
     * In the first enclosing class, find the path to the top-level member that contains {@code
     * path}.
     *
     * @param path the path whose leaf is the target
     * @return path to a top-level member containing the leaf of {@code path}
     */
    @SuppressWarnings("interning:not.interned") // AST node comparison
    private @Nullable TreePath findTopLevelClassMemberForTree(TreePath path) {
        if (TreeUtils.isClassTree(path.getLeaf())) {
            path = path.getParentPath();
            if (path == null) {
                return null;
            }
        }
        ClassTree enclosingClass = TreePathUtil.enclosingClass(path);
        if (enclosingClass != null) {
            TreePath searchPath = path;
            while (searchPath.getParentPath() != null
                    && searchPath.getParentPath().getLeaf() != enclosingClass) {
                searchPath = searchPath.getParentPath();
            }
            if (searchPath != path
                    && searchPath.getParentPath() != null
                    && searchPath.getParentPath().getLeaf() == enclosingClass) {
                return searchPath;
            }
        }
        return null;
    }

    /**
     * Side-effects argument {@code selfType} to make it @Initialized or @UnderInitialization,
     * depending on whether all fields have been set.
     *
     * @param tree a tree
     * @param selfType the type to side-effect
     * @param path a path
     */
    protected void setSelfTypeInInitializationCode(
            Tree tree, AnnotatedDeclaredType selfType, TreePath path) {
        ClassTree enclosingClass = TreePathUtil.enclosingClass(path);
        Type classType = ((JCTree) enclosingClass).type;
        AnnotationMirror annotation = null;

        // If all fields are initialized-only, and they are all initialized,
        // then:
        //  - if the class is final, this is @Initialized
        //  - otherwise, this is @UnderInitialization(CurrentClass) as
        //    there might still be subclasses that need initialization.
        if (areAllFieldsInitializedOnly(enclosingClass)) {
            InitializationStore store = getStoreBefore(tree);
            // Equivalent to, but cheaper than,
            // getUninitializedFields(store, path, false, Collections.emptyList()).isEmpty().
            if (store != null && !hasUninitializedInstanceFields(store, enclosingClass)) {
                if (classType.isFinal()) {
                    annotation = INITIALIZED;
                } else {
                    annotation = createUnderInitializationAnnotation(classType);
                }
            }
        }

        if (annotation == null) {
            annotation = getUnderInitializationAnnotationOfSuperType(classType);
        }
        selfType.replaceAnnotation(annotation);
    }

    /**
     * Returns an {@link UnderInitialization} annotation that has the superclass of {@code type} as
     * type frame.
     *
     * @param type a type
     * @return true an {@link UnderInitialization} for the supertype of {@code type}
     */
    protected AnnotationMirror getUnderInitializationAnnotationOfSuperType(TypeMirror type) {
        // Find supertype if possible.
        AnnotationMirror annotation;
        List<? extends TypeMirror> superTypes = types.directSupertypes(type);
        TypeMirror superClass = null;
        for (TypeMirror superType : superTypes) {
            ElementKind kind = types.asElement(superType).getKind();
            if (kind == ElementKind.CLASS) {
                superClass = superType;
                break;
            }
        }
        // Create annotation.
        if (superClass != null) {
            annotation = createUnderInitializationAnnotation(superClass);
        } else {
            annotation = underInitializationObjectAnnotation;
        }
        return annotation;
    }

    /**
     * Returns whether the specified field is unused, given the specified annotations on the
     * receiver.
     *
     * @param field the field to check
     * @param receiverAnnos the annotations on the receiver
     * @return whether {@code field} is unused given {@code receiverAnnos}
     */
    protected boolean isUnused(
            VariableTree field, Collection<? extends AnnotationMirror> receiverAnnos) {
        if (receiverAnnos.isEmpty()) {
            return false;
        }

        AnnotationMirror unused =
                getDeclAnnotation(TreeUtils.elementFromDeclaration(field), Unused.class);
        if (unused == null) {
            return false;
        }

        Name when = AnnotationUtils.getElementValueClassName(unused, unusedWhenElement);
        for (AnnotationMirror anno : receiverAnnos) {
            Name annoName = ((TypeElement) anno.getAnnotationType().asElement()).getQualifiedName();
            if (InternalUtils.sameName(annoName, when)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Are all fields initialized-only?
     *
     * <p>The result depends only on the field declarations of {@code classTree}, so it is cached:
     * this method is called for every {@link #getSelfType(Tree)} query in initialization code, and
     * recomputing it would make checking a class quadratic in its number of fields.
     *
     * @param classTree the class to query
     * @return true if all fields are initialized-only
     */
    protected boolean areAllFieldsInitializedOnly(ClassTree classTree) {
        return allFieldsInitializedOnlyCache.computeIfAbsent(
                classTree, this::computeAreAllFieldsInitializedOnly);
    }

    /**
     * Computes {@link #areAllFieldsInitializedOnly(ClassTree)}, without caching.
     *
     * @param classTree the class to query
     * @return true if all fields are initialized-only
     */
    private boolean computeAreAllFieldsInitializedOnly(ClassTree classTree) {
        for (Tree member : classTree.getMembers()) {
            if (!(member instanceof VariableTree)) {
                continue;
            }
            VariableTree var = (VariableTree) member;
            VariableElement varElt = TreeUtils.elementFromDeclaration(var);
            // var is not initialized-only
            if (getDeclAnnotation(varElt, NotOnlyInitialized.class) != null) {
                // var is not static -- need a check of initializer blocks,
                // not of constructor which is where this is used
                if (!varElt.getModifiers().contains(Modifier.STATIC)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Returns the non-static fields declared in {@code classTree}, in declaration order. The result
     * is cached and must not be modified.
     *
     * @param classTree a class
     * @return the non-static fields declared in {@code classTree}
     */
    List<VariableTree> getInstanceFields(ClassTree classTree) {
        return instanceFieldsCache.computeIfAbsent(
                classTree,
                ct -> {
                    List<VariableTree> result = new ArrayList<>();
                    for (VariableTree field : TreeUtils.fieldsFromClassTree(ct)) {
                        if (!ElementUtils.isStatic(TreeUtils.elementFromDeclaration(field))) {
                            result.add(field);
                        }
                    }
                    return result;
                });
    }

    /**
     * Returns the static fields declared in {@code classTree}, in declaration order. The result is
     * cached and must not be modified.
     *
     * @param classTree a class
     * @return the static fields declared in {@code classTree}
     */
    List<VariableTree> getStaticFields(ClassTree classTree) {
        return staticFieldsCache.computeIfAbsent(
                classTree,
                ct -> {
                    List<VariableTree> result = new ArrayList<>();
                    for (VariableTree field : TreeUtils.fieldsFromClassTree(ct)) {
                        if (ElementUtils.isStatic(TreeUtils.elementFromDeclaration(field))) {
                            result.add(field);
                        }
                    }
                    return result;
                });
    }

    /**
     * Returns the fields declared in {@code classTree}, filtered by {@code isStatic}, in
     * declaration order. The result is cached and must not be modified.
     *
     * @param classTree a class
     * @param isStatic whether to return static fields or instance fields
     * @return the fields declared in {@code classTree} with the given static modifier
     */
    List<VariableTree> getFields(ClassTree classTree, boolean isStatic) {
        return isStatic ? getStaticFields(classTree) : getInstanceFields(classTree);
    }

    /**
     * Returns true if some instance field of {@code classTree} is not initialized in {@code store}.
     * This is equivalent to {@code !getUninitializedFields(store, path, false,
     * Collections.emptyList()).isEmpty()} for a {@code path} whose enclosing class is {@code
     * classTree}, but does not build the list and stops at the first uninitialized field.
     *
     * <p>The fields are examined from the last-declared one backwards: fields are commonly
     * initialized in declaration order, so while a constructor or field initializer is still
     * running, the last-declared field is the one most likely to be uninitialized. This keeps the
     * cost of a query in initialization code independent of the number of fields in the common
     * case, rather than linear in it.
     *
     * @param store a store
     * @param classTree the class whose instance fields to check
     * @return true if some instance field of {@code classTree} is not initialized in {@code store}
     */
    boolean hasUninitializedInstanceFields(InitializationStore store, ClassTree classTree) {
        return hasUninitializedInstanceFields(store, null, classTree);
    }

    /**
     * Returns true if some instance field of {@code classTree} is not initialized according to
     * {@code store} and optional {@code targetStore}.
     *
     * @param store a store
     * @param targetStore optional target checker store
     * @param classTree the class whose instance fields to check
     * @return true if some instance field of {@code classTree} is not initialized
     */
    boolean hasUninitializedInstanceFields(
            InitializationStore store,
            @Nullable CFAbstractStore<?, ?> targetStore,
            ClassTree classTree) {
        List<VariableTree> fields = getInstanceFields(classTree);
        for (int i = fields.size() - 1; i >= 0; i--) {
            VariableTree field = fields.get(i);
            if (isUnused(field, Collections.emptyList())) {
                continue; // don't consider unused fields
            }
            VariableElement elem = TreeUtils.elementFromDeclaration(field);
            if (!isFieldInitialized(store, targetStore, field, elem)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Determines whether {@code field} is initialized according to {@code store} and {@code
     * targetStore}. The default implementation checks {@code store.isFieldInitialized(elem)}.
     * Subclasses may override this to take a target checker into account.
     *
     * @param store a store for the initialization checker
     * @param targetStore optional store for the target checker
     * @param field the field declaration
     * @param elem element for {@code field}
     * @return true if {@code field} is initialized
     */
    protected boolean isFieldInitialized(
            InitializationStore store,
            @Nullable CFAbstractStore<?, ?> targetStore,
            VariableTree field,
            VariableElement elem) {
        return store.isFieldInitialized(elem);
    }

    /**
     * Returns the fields that are possibly uninitialized in a given store, without taking into
     * account the target checker.
     *
     * <p>I.e., this method returns all fields that have not been assigned, without considering
     * fields that may be considered initialized by the target checker even though they have not
     * been explicitly assigned. See {@link
     * InitializationAnnotatedTypeFactory#getUninitializedFields( InitializationStore,
     * CFAbstractStore, TreePath, boolean, Collection)} for a method that does take the target
     * checker into account.
     *
     * @param store a store
     * @param path the current path, used to determine the current class
     * @param isStatic whether to report static fields or instance fields
     * @param receiverAnnotations the annotations on the receiver
     * @return the fields that are not yet initialized in a given store
     */
    public List<VariableTree> getUninitializedFields(
            InitializationStore store,
            TreePath path,
            boolean isStatic,
            Collection<? extends AnnotationMirror> receiverAnnotations) {
        ClassTree currentClass = TreePathUtil.enclosingClass(path);
        List<VariableTree> fields = getFields(currentClass, isStatic);
        List<VariableTree> uninit = new ArrayList<>();
        for (VariableTree field : fields) {
            if (isUnused(field, receiverAnnotations)) {
                continue; // don't consider unused fields
            }
            VariableElement fieldElem = TreeUtils.elementFromDeclaration(field);
            if (!store.isFieldInitialized(fieldElem)) {
                uninit.add(field);
            }
        }
        return uninit;
    }

    /**
     * Returns the fields that are initialized in the given store.
     *
     * @param store a store
     * @param path the current path; used to compute the current class
     * @return the fields that are initialized in the given store
     */
    public List<VariableTree> getInitializedFields(InitializationStore store, TreePath path) {
        // TODO: Instead of passing the TreePath around, can we use
        // getCurrentClassTree?
        ClassTree currentClass = TreePathUtil.enclosingClass(path);
        List<VariableTree> fields = TreeUtils.fieldsFromClassTree(currentClass);
        List<VariableTree> initializedFields = new ArrayList<>();
        for (VariableTree field : fields) {
            VariableElement fieldElem = TreeUtils.elementFromDeclaration(field);
            if (!ElementUtils.isStatic(fieldElem)) {
                if (store.isFieldInitialized(fieldElem)) {
                    initializedFields.add(field);
                }
            }
        }
        return initializedFields;
    }

    @Override
    public boolean isNotFullyInitializedReceiver(MethodTree methodTree) {
        if (super.isNotFullyInitializedReceiver(methodTree)) {
            return true;
        }
        AnnotatedDeclaredType receiverType = getAnnotatedType(methodTree).getReceiverType();
        if (receiverType != null) {
            return isUnknownInitialization(receiverType) || isUnderInitialization(receiverType);
        } else {
            // There is no receiver e.g. in static methods.
            return false;
        }
    }

    /**
     * Creates a {@link UnknownInitialization} annotation with a given type frame.
     *
     * @param typeFrame the type down to which some value has been initialized
     * @return an {@link UnknownInitialization} annotation with the given argument
     */
    public AnnotationMirror createUnknownInitializationAnnotation(Class<?> typeFrame) {
        assert typeFrame != null;
        AnnotationBuilder builder =
                new AnnotationBuilder(processingEnv, UnknownInitialization.class);
        builder.setValue("value", typeFrame);
        return builder.build();
    }

    /**
     * Creates an {@link UnknownInitialization} annotation with a given type frame.
     *
     * @param typeFrame the type down to which some value has been initialized
     * @return an {@link UnknownInitialization} annotation with the given argument
     */
    public AnnotationMirror createUnknownInitializationAnnotation(TypeMirror typeFrame) {
        assert typeFrame != null;
        AnnotationBuilder builder =
                new AnnotationBuilder(processingEnv, UnknownInitialization.class);
        builder.setValue("value", typeFrame);
        return builder.build();
    }

    /**
     * Is {@code anno} the {@link UnderInitialization} annotation (with any type frame)?
     *
     * @param anno the annotation to check
     * @return true if {@code anno} is {@link UnderInitialization}
     */
    public boolean isUnderInitialization(AnnotationMirror anno) {
        return areSameByClass(anno, UnderInitialization.class);
    }

    /**
     * Is {@code anno} the {@link UnknownInitialization} annotation (with any type frame)?
     *
     * @param anno the annotation to check
     * @return true if {@code anno} is {@link UnknownInitialization}
     */
    public boolean isUnknownInitialization(AnnotationMirror anno) {
        return areSameByClass(anno, UnknownInitialization.class);
    }

    /**
     * Is {@code anno} the bottom annotation?
     *
     * @param anno the annotation to check
     * @return true if {@code anno} is {@link FBCBottom}
     */
    public boolean isFbcBottom(AnnotationMirror anno) {
        return AnnotationUtils.areSame(anno, FBCBOTTOM);
    }

    /**
     * Is {@code anno} the {@link Initialized} annotation?
     *
     * @param anno the annotation to check
     * @return true if {@code anno} is {@link Initialized}
     */
    public boolean isInitialized(AnnotationMirror anno) {
        return AnnotationUtils.areSame(anno, INITIALIZED);
    }

    /**
     * Does {@code anno} have the annotation {@link UnderInitialization} (with any type frame)?
     *
     * @param anno the annotation to check
     * @return true if {@code anno} has {@link UnderInitialization}
     */
    public boolean isUnderInitialization(AnnotatedTypeMirror anno) {
        return anno.hasEffectiveAnnotation(UnderInitialization.class);
    }

    /**
     * Does {@code anno} have the annotation {@link UnknownInitialization} (with any type frame)?
     *
     * @param anno the annotation to check
     * @return true if {@code anno} has {@link UnknownInitialization}
     */
    public boolean isUnknownInitialization(AnnotatedTypeMirror anno) {
        return anno.hasEffectiveAnnotation(UnknownInitialization.class);
    }

    /**
     * Does {@code anno} have the bottom annotation?
     *
     * @param anno the annotation to check
     * @return true if {@code anno} has {@link FBCBottom}
     */
    public boolean isFbcBottom(AnnotatedTypeMirror anno) {
        return anno.hasEffectiveAnnotation(FBCBottom.class);
    }

    /**
     * Does {@code anno} have the annotation {@link Initialized}?
     *
     * @param anno the annotation to check
     * @return true if {@code anno} has {@link Initialized}
     */
    public boolean isInitialized(AnnotatedTypeMirror anno) {
        return anno.hasEffectiveAnnotation(Initialized.class);
    }

    /**
     * Return true if the type is initialized with respect to the given frame -- that is, all of the
     * fields of the frame are initialized.
     *
     * @param type the type whose initialization type qualifiers to check
     * @param frame a class in {@code type}'s class hierarchy
     * @return true if the type is initialized for the given frame
     */
    public boolean isInitializedForFrame(AnnotatedTypeMirror type, TypeMirror frame) {
        if (isInitialized(type)) {
            return true;
        }

        AnnotationMirror initializationAnno =
                type.getEffectiveAnnotationInHierarchy(UNKNOWN_INITIALIZATION);
        if (initializationAnno == null) {
            initializationAnno = type.getEffectiveAnnotationInHierarchy(UNDER_INITALIZATION);
        }

        TypeMirror typeFrame = getTypeFrameFromAnnotation(initializationAnno);
        Types types = processingEnv.getTypeUtils();
        return types.isSubtype(typeFrame, types.erasure(frame));
    }

    /**
     * Returns the type frame (that is, the argument) of a given initialization annotation.
     *
     * @param annotation a {@link UnderInitialization} or {@link UnknownInitialization} annotation
     * @return the annotation's argument
     */
    public TypeMirror getTypeFrameFromAnnotation(AnnotationMirror annotation) {
        if (AnnotationUtils.areSameByName(annotation, UNDER_INITALIZATION)) {
            return AnnotationUtils.getElementValue(
                    annotation,
                    underInitializationValueElement,
                    TypeMirror.class,
                    objectTypeMirror);
        } else {
            return AnnotationUtils.getElementValue(
                    annotation,
                    unknownInitializationValueElement,
                    TypeMirror.class,
                    objectTypeMirror);
        }
    }

    @Override
    protected QualifierHierarchy createQualifierHierarchy() {
        return new InitializationQualifierHierarchy();
    }

    @Override
    protected TypeAnnotator createTypeAnnotator() {
        return new ListTypeAnnotator(
                super.createTypeAnnotator(), new CommitmentTypeAnnotator(this));
    }

    /**
     * Returns {@code false}. Redundancy in only the initialization hierarchy is ok and may even be
     * caused by implicit default annotations. The parent checker should determine whether to warn
     * about redundancy.
     */
    @Override
    public boolean shouldWarnIfStubRedundantWithBytecode() {
        return false;
    }

    @Override
    protected TreeAnnotator createTreeAnnotator() {
        // Don't call super.createTreeAnnotator because we want our CommitmentTreeAnnotator
        // instead of the default PropagationTreeAnnotator
        List<TreeAnnotator> treeAnnotators = new ArrayList<>(2);
        treeAnnotators.add(new LiteralTreeAnnotator(this).addStandardLiteralQualifiers());
        if (dependentTypesHelper.hasDependentAnnotations()) {
            treeAnnotators.add(dependentTypesHelper.createDependentTypesTreeAnnotator());
        }
        treeAnnotators.add(new CommitmentTreeAnnotator(this));
        return new ListTreeAnnotator(treeAnnotators);
    }

    /**
     * This type annotator adds the correct UnderInitialization annotation to super constructors.
     */
    protected class CommitmentTypeAnnotator extends TypeAnnotator {

        /**
         * Creates a new CommitmentTypeAnnotator.
         *
         * @param atypeFactory this factory
         */
        public CommitmentTypeAnnotator(InitializationParentAnnotatedTypeFactory atypeFactory) {
            super(atypeFactory);
        }

        @Override
        public Void visitExecutable(AnnotatedExecutableType t, Void p) {
            Void result = super.visitExecutable(t, p);
            Element elem = t.getElement();
            if (elem.getKind() == ElementKind.CONSTRUCTOR) {
                AnnotatedDeclaredType returnType = (AnnotatedDeclaredType) t.getReturnType();
                DeclaredType underlyingType = returnType.getUnderlyingType();
                // TODO: Make sure we check explicit annotations somewhere.
                returnType.replaceAnnotation(
                        getUnderInitializationAnnotationOfSuperType(underlyingType));
            }
            return result;
        }
    }

    /**
     * This tree annotator modifies the propagation tree annotator to add propagation rules for the
     * freedom-before-commitment system.
     */
    protected class CommitmentTreeAnnotator extends PropagationTreeAnnotator {

        /**
         * Creates a new CommitmentTreeAnnotator.
         *
         * @param initializationAnnotatedTypeFactory this factory
         */
        public CommitmentTreeAnnotator(
                InitializationParentAnnotatedTypeFactory initializationAnnotatedTypeFactory) {
            super(initializationAnnotatedTypeFactory);
        }

        @Override
        public Void visitMethod(MethodTree tree, AnnotatedTypeMirror p) {
            Void result = super.visitMethod(tree, p);
            if (TreeUtils.isConstructor(tree)) {
                assert p instanceof AnnotatedExecutableType;
                AnnotatedExecutableType exeType = (AnnotatedExecutableType) p;
                AnnotatedDeclaredType returnType = (AnnotatedDeclaredType) exeType.getReturnType();
                DeclaredType underlyingType = returnType.getUnderlyingType();
                AnnotationMirror a = getUnderInitializationAnnotationOfSuperType(underlyingType);
                returnType.replaceAnnotation(a);
                // The enclosing type of the return type, the type of Outer.this in the body, is
                // set from the constructor's receiver by AnnotatedTypeFactory after defaulting, so
                // an explicit receiver parameter (e.g. @UnknownInitialization Outer Outer.this)
                // needs no handling here.
            }
            return result;
        }

        @Override
        public Void visitNewClass(NewClassTree tree, AnnotatedTypeMirror p) {
            super.visitNewClass(tree, p);
            if (!areArgumentsInitialized(tree)) {
                Type type = ((JCTree) tree).type;
                p.replaceAnnotation(createUnderInitializationAnnotation(type));
                return null;
            }
            p.replaceAnnotation(INITIALIZED);
            return null;
        }

        /**
         * Returns true if every argument of {@code tree} is initialized or {@code @FBCBottom}, as
         * far as {@link #isArgumentInitialized} can tell. The initialization qualifier of {@code
         * tree} is {@code @Initialized} exactly when this method returns true.
         *
         * @param tree a new class tree
         * @return true if every argument of {@code tree} is initialized or {@code @FBCBottom}
         */
        private boolean areArgumentsInitialized(NewClassTree tree) {
            for (ExpressionTree arg : tree.getArguments()) {
                if (!isArgumentInitialized(arg)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Returns false if the given argument of a class instance creation is not initialized and
         * not {@code @FBCBottom}.
         *
         * <p>A class instance creation, a conditional expression, and a switch expression are
         * checked through their parts rather than through their type: the qualifier of a class
         * instance creation depends only on its arguments, and the value of a conditional or switch
         * expression is one of its result expressions. Such an argument may be a poly expression,
         * whose type arguments are inferred together with the enclosing class instance creation;
         * that inference asks for the constructor type of the enclosing class instance creation,
         * which this tree annotator computes, so requesting the type of the argument here would
         * recurse without end. This holds, for example, for a class instance creation with a
         * diamond, as in {@code new C<>(args)} or {@code new C<>(args) {...}}. Any other poly
         * expression argument, such as a generic method invocation or a lambda, is not checked, and
         * this method returns true for it.
         *
         * @param argument an argument of a class instance creation, or a part of one
         * @return false if {@code argument} is known not to be initialized or {@code @FBCBottom}
         */
        private boolean isArgumentInitialized(ExpressionTree argument) {
            ExpressionTree arg = TreeUtils.withoutParens(argument);
            if (arg instanceof NewClassTree) {
                return areArgumentsInitialized((NewClassTree) arg);
            }
            if (arg instanceof ConditionalExpressionTree) {
                ConditionalExpressionTree conditional = (ConditionalExpressionTree) arg;
                return isArgumentInitialized(conditional.getTrueExpression())
                        && isArgumentInitialized(conditional.getFalseExpression());
            }
            if (TreeUtils.isSwitchExpression(arg)) {
                Boolean result =
                        new FunctionalSwitchExpressionScanner<Boolean, Void>(
                                        (ExpressionTree resultExpression, Void unused) ->
                                                isArgumentInitialized(resultExpression),
                                        (r1, r2) -> (r1 == null || r1) && (r2 == null || r2))
                                .scanSwitchExpression(arg, null);
                return result == null || result;
            }
            if (!TreeUtils.isStandaloneExpression(arg)) {
                return true;
            }
            AnnotatedTypeMirror t = getAnnotatedType(arg);
            return isInitialized(t) || isFbcBottom(t);
        }

        @Override
        public Void visitLiteral(LiteralTree tree, AnnotatedTypeMirror type) {
            if (tree.getKind() != Tree.Kind.NULL_LITERAL) {
                type.addAnnotation(INITIALIZED);
            }
            return super.visitLiteral(tree, type);
        }

        @Override
        public Void visitNewArray(NewArrayTree tree, AnnotatedTypeMirror type) {
            // The most precise element type for `new Object[] {null}` is @FBCBottom, but
            // the most useful element type is @Initialized (which is also accurate).
            AnnotatedArrayType arrayType = (AnnotatedArrayType) type;
            AnnotatedTypeMirror componentType = arrayType.getComponentType();
            if (componentType.hasEffectiveAnnotation(FBCBOTTOM)) {
                componentType.replaceAnnotation(INITIALIZED);
            }
            return null;
        }

        @Override
        public Void visitMemberSelect(
                MemberSelectTree tree, AnnotatedTypeMirror annotatedTypeMirror) {
            if (TreeUtils.isArrayLengthAccess(tree)) {
                annotatedTypeMirror.replaceAnnotation(INITIALIZED);
            }
            return super.visitMemberSelect(tree, annotatedTypeMirror);
        }

        /* The result of a binary or unary operator is either primitive or a String.
         * Primitives have no fields and are thus always @Initialized.
         * Since all String constructors return @Initialized strings, Strings
         * are also always @Initialized. */

        @Override
        public Void visitBinary(BinaryTree tree, AnnotatedTypeMirror type) {
            return null;
        }

        @Override
        public Void visitUnary(UnaryTree tree, AnnotatedTypeMirror type) {
            return null;
        }
    }

    /** The {@link QualifierHierarchy} for the initialization type system. */
    protected class InitializationQualifierHierarchy extends MostlyNoElementQualifierHierarchy {

        /** Qualifier kind for the @{@link UnknownInitialization} annotation. */
        private final QualifierKind UNKNOWN_INIT;

        /** Qualifier kind for the @{@link UnderInitialization} annotation. */
        private final QualifierKind UNDER_INIT;

        /** Create an InitializationQualifierHierarchy. */
        protected InitializationQualifierHierarchy() {
            super(
                    InitializationParentAnnotatedTypeFactory.this.getSupportedTypeQualifiers(),
                    InitializationParentAnnotatedTypeFactory.this.elements,
                    InitializationParentAnnotatedTypeFactory.this);
            UNKNOWN_INIT = getQualifierKind(UNKNOWN_INITIALIZATION);
            UNDER_INIT = getQualifierKind(UNDER_INITALIZATION);
        }

        @Override
        public boolean isSubtypeWithElements(
                AnnotationMirror subAnno,
                QualifierKind subKind,
                AnnotationMirror superAnno,
                QualifierKind superKind) {
            if (!subKind.isSubtypeOf(superKind)) {
                return false;
            } else if ((subKind == UNDER_INIT && superKind == UNDER_INIT)
                    || (subKind == UNDER_INIT && superKind == UNKNOWN_INIT)
                    || (subKind == UNKNOWN_INIT && superKind == UNKNOWN_INIT)) {
                // Thus, we only need to look at the type frame.
                TypeMirror frame1 = getTypeFrameFromAnnotation(subAnno);
                TypeMirror frame2 = getTypeFrameFromAnnotation(superAnno);
                return types.isSubtype(frame1, frame2);
            } else {
                return true;
            }
        }

        @Override
        protected AnnotationMirror leastUpperBoundWithElements(
                AnnotationMirror anno1,
                QualifierKind qual1,
                AnnotationMirror anno2,
                QualifierKind qual2,
                QualifierKind lubKind) {
            // Handle the case where one is a subtype of the other.
            if (isSubtypeWithElements(anno1, qual1, anno2, qual2)) {
                return anno2;
            } else if (isSubtypeWithElements(anno2, qual2, anno1, qual1)) {
                return anno1;
            }
            boolean unknowninit1 = isUnknownInitialization(anno1);
            boolean unknowninit2 = isUnknownInitialization(anno2);
            boolean underinit1 = isUnderInitialization(anno1);
            boolean underinit2 = isUnderInitialization(anno2);

            // Handle @Initialized.
            if (isInitialized(anno1)) {
                assert underinit2;
                return createUnknownInitializationAnnotation(getTypeFrameFromAnnotation(anno2));
            } else if (isInitialized(anno2)) {
                assert underinit1;
                return createUnknownInitializationAnnotation(getTypeFrameFromAnnotation(anno1));
            }

            if (underinit1 && underinit2) {
                return createUnderInitializationAnnotation(
                        lubTypeFrame(
                                getTypeFrameFromAnnotation(anno1),
                                getTypeFrameFromAnnotation(anno2)));
            }

            assert (unknowninit1 || underinit1) && (unknowninit2 || underinit2);
            return createUnknownInitializationAnnotation(
                    lubTypeFrame(
                            getTypeFrameFromAnnotation(anno1), getTypeFrameFromAnnotation(anno2)));
        }

        /**
         * Returns the least upper bound of two Java basetypes (without annotations).
         *
         * @param a the first argument
         * @param b the second argument
         * @return the lub of the two arguments
         */
        protected TypeMirror lubTypeFrame(TypeMirror a, TypeMirror b) {
            if (types.isSubtype(a, b)) {
                return b;
            } else if (types.isSubtype(b, a)) {
                return a;
            }

            return TypesUtils.leastUpperBound(a, b, processingEnv);
        }

        @Override
        protected AnnotationMirror greatestLowerBoundWithElements(
                AnnotationMirror anno1,
                QualifierKind qual1,
                AnnotationMirror anno2,
                QualifierKind qual2,
                QualifierKind glbKind) {
            // Handle the case where one is a subtype of the other.
            if (isSubtypeWithElements(anno1, qual1, anno2, qual2)) {
                return anno1;
            } else if (isSubtypeWithElements(anno2, qual2, anno1, qual1)) {
                return anno2;
            }
            boolean unknowninit1 = isUnknownInitialization(anno1);
            boolean unknowninit2 = isUnknownInitialization(anno2);
            boolean underinit1 = isUnderInitialization(anno1);
            boolean underinit2 = isUnderInitialization(anno2);

            // Handle @Initialized.
            if (isInitialized(anno1)) {
                assert underinit2;
                return FBCBOTTOM;
            } else if (isInitialized(anno2)) {
                assert underinit1;
                return FBCBOTTOM;
            }

            TypeMirror typeFrame =
                    TypesUtils.greatestLowerBound(
                            getTypeFrameFromAnnotation(anno1),
                            getTypeFrameFromAnnotation(anno2),
                            processingEnv);
            if (typeFrame.getKind() == TypeKind.ERROR
                    || typeFrame.getKind() == TypeKind.INTERSECTION) {
                return FBCBOTTOM;
            }

            if (underinit1 && underinit2) {
                return createUnderInitializationAnnotation(typeFrame);
            }

            assert (unknowninit1 || underinit1) && (unknowninit2 || underinit2);
            return createUnderInitializationAnnotation(typeFrame);
        }
    }

    // TODO: check where this method should go.
    @Override
    protected ParameterizedExecutableType methodFromUse(
            ExpressionTree tree,
            ExecutableElement methodElt,
            AnnotatedTypeMirror receiverType,
            boolean inferTypeArgs) {
        ParameterizedExecutableType x =
                super.methodFromUse(tree, methodElt, receiverType, inferTypeArgs);
        if (tree instanceof MemberReferenceTree
                && ((MemberReferenceTree) tree).getMode() == ReferenceMode.NEW) {
            x.executableType.getReturnType().replaceAnnotation(INITIALIZED);
        }
        return x;
    }
}
