package org.checkerframework.common.basetype;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.ArrayTypeTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IntersectionTypeTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.WildcardTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.CanonicalName;
import org.checkerframework.framework.qual.TargetLocations;
import org.checkerframework.framework.qual.TypeUseLocation;
import org.checkerframework.framework.source.DiagMessage;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedPrimitiveType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedUnionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.AnnotatedTypeParameterBounds;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.TypeHierarchy;
import org.checkerframework.framework.type.visitor.AnnotatedTypeScanner;
import org.checkerframework.framework.type.visitor.SimpleAnnotatedTypeScanner;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypeAnnotationUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.ArrayMap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;

/**
 * A visitor to validate the types in a tree.
 *
 * <p>The validator is called on the type of every expression, such as on the right-hand side of
 * {@code x = Optional.of(Optional.of("baz"));}. However, note that the type of the right-hand side
 * is {@code Optional<? extends Object>}, not {@code Optional<Optional<String>>}.
 *
 * <p>Note: A TypeValidator (this class and its subclasses) cannot tell whether an annotation was
 * written by a programmer or defaulted/inferred/computed by the Checker Framework, because the
 * AnnotatedTypeMirror does not make distinctions about which annotations in an AnnotatedTypeMirror
 * were explicitly written and which were added by a checker. To issue a warning/error only when a
 * programmer writes an annotation, override {@link BaseTypeVisitor#visitAnnotatedType} and {@link
 * BaseTypeVisitor#visitVariable}.
 */
public class BaseTypeValidator extends AnnotatedTypeScanner<Void, Tree> implements TypeValidator {
    /** Is the type valid? This is side-effected by the visitor, and read at the end of visiting. */
    protected boolean isValid = true;

    /** Should the primary annotation on the top level type be checked? */
    protected boolean checkTopLevelDeclaredOrPrimitiveType = true;

    /** BaseTypeChecker. */
    protected final BaseTypeChecker checker;

    /** BaseTypeVisitor. */
    protected final BaseTypeVisitor<?> visitor;

    /** AnnotatedTypeFactory. */
    protected final AnnotatedTypeFactory atypeFactory;

    /** The qualifer hierarchy. */
    protected final QualifierHierarchy qualHierarchy;

    /** True if "-AignoreTargetLocations" was passed on the command line. */
    protected final boolean ignoreTargetLocations;

    /**
     * Mapping from qualifier canonical names to their declared type-use locations, as specified by
     * the {@link org.checkerframework.framework.qual.TargetLocations} meta-annotation.
     */
    protected final Map<@CanonicalName String, List<TypeUseLocation>> qualAllowedLocations;

    /**
     * True if no supported qualifier in this type system declares {@link
     * org.checkerframework.framework.qual.TargetLocations}. Used to short-circuit target-location
     * checks.
     */
    protected final boolean noQualHasTargetLocations;

    /**
     * Creates a new BaseTypeValidator.
     *
     * @param checker the checker
     * @param visitor the visitor
     * @param atypeFactory the type factory
     */
    // TODO: clean up coupling between components
    public BaseTypeValidator(
            BaseTypeChecker checker,
            BaseTypeVisitor<?> visitor,
            AnnotatedTypeFactory atypeFactory) {
        this.checker = checker;
        this.visitor = visitor;
        this.atypeFactory = atypeFactory;
        this.qualHierarchy = atypeFactory.getQualifierHierarchy();
        this.ignoreTargetLocations = checker.getBooleanOption("ignoreTargetLocations");
        this.qualAllowedLocations = createQualAllowedLocations(atypeFactory);
        boolean anyHas = false;
        for (List<TypeUseLocation> locs : qualAllowedLocations.values()) {
            if (locs != null) {
                anyHas = true;
                break;
            }
        }
        this.noQualHasTargetLocations = !anyHas;
    }

    /**
     * Create a new map, which is used for declared type-use locations lookup.
     *
     * @param atypeFactory the annotated type factory
     * @return a new mapping from strings of qualifier names to their declared type-use locations
     */
    private static Map<@CanonicalName String, List<TypeUseLocation>> createQualAllowedLocations(
            AnnotatedTypeFactory atypeFactory) {
        HashMap<@CanonicalName String, List<TypeUseLocation>> qualAllowedLocations =
                new HashMap<>();
        for (String qual : atypeFactory.getSupportedTypeQualifierNames()) {
            Element elem = atypeFactory.getElementUtils().getTypeElement(qual);
            TargetLocations tls = elem.getAnnotation(TargetLocations.class);
            // @Target({ElementType.TYPE_USE})} together with no @TargetLocations(...) means that
            // the qualifier can be written on any type use.
            if (tls == null) {
                qualAllowedLocations.put(qual, null);
                continue;
            }
            List<TypeUseLocation> locations = Arrays.asList(tls.value());
            qualAllowedLocations.put(qual, locations);
        }
        return qualAllowedLocations;
    }

    /**
     * Validate the type against the given tree. This method both issues error messages and also
     * returns a boolean value.
     *
     * <p>This is the entry point to the type validator. Neither this method nor visit should be
     * called directly by a visitor, only use {@link BaseTypeVisitor#validateTypeOf(Tree)}.
     *
     * <p>This method is only called on top-level types, but it validates the entire type including
     * components of a compound type. Subclasses should override this only if there is special-case
     * behavior that should be performed only on top-level types.
     *
     * @param type the type to validate
     * @param tree the tree from which the type originated. If the tree is a method tree, {@code
     *     type} is its return type. If the tree is a variable tree, {@code type} is the variable's
     *     type.
     * @return true if the type is valid
     */
    @Override
    public boolean isValid(AnnotatedTypeMirror type, Tree tree) {
        List<DiagMessage> diagMessages = isValidStructurally(type);
        if (!diagMessages.isEmpty()) {
            for (DiagMessage d : diagMessages) {
                checker.report(tree, d);
            }
            return false;
        }
        this.isValid = true;
        this.checkTopLevelDeclaredOrPrimitiveType =
                shouldCheckTopLevelDeclaredOrPrimitiveType(type, tree);
        visit(type, tree);
        return this.isValid;
    }

    /**
     * Should the top-level declared or primitive type be checked?
     *
     * <p>If {@code type} is not a declared, primitive, or union type, then this method returns
     * true. The alternatives of a top-level union type are also top-level types.
     *
     * <p>Top-level type is not checked if tree is a local variable or an expression tree.
     *
     * @param type the AnnotatedTypeMirror being validated
     * @param tree a Tree whose type is {@code type}
     * @return true if the top-level type should be checked, if {@code type} is a declared,
     *     primitive, or union type
     */
    protected boolean shouldCheckTopLevelDeclaredOrPrimitiveType(
            AnnotatedTypeMirror type, Tree tree) {
        if (type.getKind() != TypeKind.DECLARED
                && type.getKind() != TypeKind.UNION
                && !type.getKind().isPrimitive()) {
            return true;
        }
        return !TreeUtils.isLocalVariable(tree)
                && (!TreeUtils.isExpressionTree(tree) || TreeUtils.isTypeTree(tree));
    }

    /**
     * Performs some well-formedness checks on the given {@link AnnotatedTypeMirror}. Returns a list
     * of failures. If successful, returns an empty list. The method will never return failures for
     * a valid type, but might not catch all invalid types.
     *
     * <p>This method ensures that the type is structurally or lexically well-formed, but it does
     * not check whether the annotations are semantically sensible. Subclasses should generally
     * override visit methods such as {@link #visitDeclared} rather than this method.
     *
     * <p>Currently, this implementation checks the following (subclasses can extend this behavior):
     *
     * <ol>
     *   <li>There should not be multiple annotations from the same qualifier hierarchy.
     *   <li>There should not be more annotations than the width of the QualifierHierarchy.
     *   <li>If the type is not a type variable, then the number of annotations should be the same
     *       as the width of the QualifierHierarchy.
     *   <li>These properties should also hold recursively for component types of arrays and for
     *       bounds of type variables and wildcards.
     * </ol>
     *
     * This does not test whether the Java type is relevant, because by the time this method is
     * called, the type includes some non-programmer-written annotations.
     *
     * @param type the type to test
     * @return list of reasons the type is invalid, or empty list if the type is valid
     */
    protected List<DiagMessage> isValidStructurally(AnnotatedTypeMirror type) {
        if (structuralScanner == null) {
            // Created lazily (rather than in a field initializer) to keep `this` from escaping
            // during construction; the captured `isTopLevelValidType` is dispatched dynamically, so
            // subclass overrides still apply. A single scanner is reused across calls -- it was a
            // per-call allocation source in checkNullness traces -- which is safe because this
            // validator is confined to the javac main thread and SimpleAnnotatedTypeScanner.visit
            // resets its state on each call. isValidStructurally is not re-entrant: it is called
            // once per top-level type and its scan only reads annotations.
            structuralScanner =
                    new SimpleAnnotatedTypeScanner<>(
                            (atm, p) -> isTopLevelValidType(atm),
                            DiagMessage::mergeLists,
                            Collections.emptyList());
        }
        return structuralScanner.visit(type, null);
    }

    /** The reusable scanner backing {@link #isValidStructurally}; see there. */
    private @Nullable SimpleAnnotatedTypeScanner<List<DiagMessage>, Void> structuralScanner = null;

    /**
     * Checks every property listed in {@link #isValidStructurally}, but only for the top level
     * type. If successful, returns an empty list. If not successful, returns diagnostics.
     *
     * @param type the type to be checked
     * @return the diagnostics indicating failure, or an empty list if successful
     */
    // This method returns a singleton or empyty list.  Its return type is List rather than
    // DiagMessage (with null indicting success) because its caller, isValidStructurally(), expects
    // a list.
    protected List<DiagMessage> isTopLevelValidType(AnnotatedTypeMirror type) {
        // multiple annotations from the same hierarchy
        AnnotationMirrorSet annotations = type.getAnnotations();
        AnnotationMirrorSet seenTops = new AnnotationMirrorSet();
        for (AnnotationMirror anno : annotations) {
            AnnotationMirror top = qualHierarchy.getTopAnnotation(anno);
            if (AnnotationUtils.containsSame(seenTops, top)) {
                return Collections.singletonList(
                        DiagMessage.error("type.invalid.conflicting.annos", annotations, type));
            }
            seenTops.add(top);
        }

        boolean canHaveEmptyAnnotationSet = QualifierHierarchy.canHaveEmptyAnnotationSet(type);

        // wrong number of annotations
        if (!canHaveEmptyAnnotationSet && seenTops.size() < qualHierarchy.getWidth()) {
            return Collections.singletonList(
                    DiagMessage.error("type.invalid.too.few.annotations", annotations, type));
        }

        // success
        return Collections.emptyList();
    }

    protected void reportValidityResult(
            @CompilerMessageKey String errorType, AnnotatedTypeMirror type, Tree p) {
        checker.reportError(p, errorType, type.getAnnotations(), type.toString());
        isValid = false;
    }

    /**
     * Like {@link #reportValidityResult}, but the type is printed in the error message without
     * annotations. This method would print "annotation @NonNull is not permitted on type int",
     * whereas {@link #reportValidityResult} would print "annotation @NonNull is not permitted on
     * type @NonNull int". In addition, when the underlying type is a compound type such as
     * {@code @Bad List<String>}, the erased type will be used, i.e., "{@code List}" will print
     * instead of "{@code @Bad List<String>}".
     */
    protected void reportValidityResultOnUnannotatedType(
            @CompilerMessageKey String errorType, AnnotatedTypeMirror type, Tree p) {
        TypeMirror underlying =
                TypeAnnotationUtils.unannotatedType(type.getErased().getUnderlyingType());
        checker.reportError(p, errorType, type.getAnnotations(), underlying.toString());
        isValid = false;
    }

    /**
     * Most errors reported by this class are of the form type.invalid. This method reports when the
     * bounds of a wildcard or type variable don't make sense. Bounds make sense when the effective
     * annotations on the upper bound are supertypes of those on the lower bounds for all
     * hierarchies. To ensure that this subtlety is not lost on users, we report
     * "bound.type.incompatible" and print the bounds along with the invalid type rather than a
     * "type.invalid".
     *
     * @param type the type with invalid bounds
     * @param tree where to report the error
     */
    protected void reportInvalidBounds(AnnotatedTypeMirror type, Tree tree) {
        final String label;
        final AnnotatedTypeMirror upperBound;
        final AnnotatedTypeMirror lowerBound;

        switch (type.getKind()) {
            case TYPEVAR:
                label = "type parameter";
                upperBound = ((AnnotatedTypeVariable) type).getUpperBound();
                lowerBound = ((AnnotatedTypeVariable) type).getLowerBound();
                break;

            case WILDCARD:
                label = "wildcard";
                upperBound = ((AnnotatedWildcardType) type).getExtendsBound();
                lowerBound = ((AnnotatedWildcardType) type).getSuperBound();
                break;

            default:
                throw new BugInCF("Type is not bounded.%ntype=%s%ntree=%s", type, tree);
        }

        checker.reportError(
                tree,
                "bound.type.incompatible",
                label,
                type.toString(),
                upperBound.toString(true),
                lowerBound.toString(true));
        isValid = false;
    }

    protected void reportInvalidType(AnnotatedTypeMirror type, Tree p) {
        reportValidityResult("type.invalid", type, p);
    }

    /**
     * Report an "annotations.on.use" error for the given type and tree.
     *
     * @param type the type with invalid annotations
     * @param p the tree where to report the error
     */
    protected void reportInvalidAnnotationsOnUse(AnnotatedTypeMirror type, Tree p) {
        reportValidityResultOnUnannotatedType("type.invalid.annotations.on.use", type, p);
    }

    @Override
    public Void visitDeclared(AnnotatedDeclaredType type, Tree tree) {
        if (hasVisited(type)) {
            return getVisited(type);
        }

        boolean skipChecks = checker.shouldSkipUses(type.getUnderlyingType().asElement());

        if (checkTopLevelDeclaredOrPrimitiveType && !skipChecks) {
            // Ensure that type use is a subtype of the element type
            // isValidUse determines the erasure of the types.

            AnnotationMirrorSet bounds =
                    atypeFactory.getTypeDeclarationBounds(type.getUnderlyingType());

            AnnotatedDeclaredType elemType = type.deepCopy();
            elemType.clearAnnotations();
            elemType.addAnnotations(bounds);

            if (!visitor.isValidUse(elemType, type, tree)) {
                reportInvalidAnnotationsOnUse(type, tree);
            }
        }
        // Set checkTopLevelDeclaredType to true, because the next time visitDeclared is called,
        // the type isn't the top level, so always do the check.
        checkTopLevelDeclaredOrPrimitiveType = true;

        if (TreeUtils.isClassTree(tree)) {
            markVisited(type, null);
            visitClassTypeParameters(type, (ClassTree) tree);
            return null;
        }

        /*
         * Try to reconstruct the ParameterizedTypeTree from the given tree.
         * TODO: there has to be a nicer way to do this...
         */
        Pair<ParameterizedTypeTree, AnnotatedDeclaredType> p =
                extractParameterizedTypeTree(tree, type);
        ParameterizedTypeTree typeArgTree = p.first;
        type = p.second;

        // Validate the type arguments of any explicitly-written enclosing types, e.g. the
        // `Outer<...>` in `Outer<...>.Inner`. The scan below (and super.visitDeclared) only
        // reaches a type's own direct type arguments; an enclosing type's arguments are buried
        // in a MemberSelectTree and would otherwise never be checked against their bounds.
        validateEnclosingTypeArgs(type, tree);

        if (typeArgTree == null) {
            return super.visitDeclared(type, tree);
        } // else

        // We put this here because we don't want to put it in visitedNodes before calling
        // super (in the else branch) because that would cause the super implementation
        // to detect that we've already visited type and to immediately return.
        markVisited(type, null);

        // We have a ParameterizedTypeTree -> visit it.

        visitParameterizedType(type, typeArgTree);

        /*
         * Instead of calling super with the unchanged "tree", adapt the
         * second argument to be the corresponding type argument tree. This
         * ensures that the first and second parameter to this method always
         * correspond. visitDeclared is the only method that had this
         * problem.
         */
        scanTypeArguments(type, typeArgTree, skipChecks);

        // Don't call the super version, because it creates a mismatch
        // between the first and second parameters.
        // return super.visitDeclared(type, tree);

        return null;
    }

    /**
     * Scans each type argument of {@code type} with its own tree.
     *
     * @param type a parameterized type
     * @param tree the tree for {@code type}
     * @param skipChecks true if uses of the class of {@code type} are skipped
     */
    private void scanTypeArguments(
            AnnotatedDeclaredType type, ParameterizedTypeTree tree, boolean skipChecks) {
        List<? extends AnnotatedTypeMirror> typeArgs = type.getTypeArguments();
        List<? extends Tree> typeArgTrees = tree.getTypeArguments();
        // May be empty for a "diamond" (inferred type args in constructor invocation).
        if (typeArgTrees.isEmpty()) {
            return;
        }
        // TODO: this should be an equality, but in the past it failed with:
        //   daikon/Debug.java; message: size mismatch for type arguments:
        //   @NonNull Object and Class<?>
        // but I didn't manage to reduce it to a test case.
        assert typeArgs.size() <= typeArgTrees.size() || skipChecks
                : "size mismatch for type arguments: " + type + " and " + tree;

        for (int i = 0; i < typeArgs.size(); ++i) {
            AnnotatedTypeMirror typeArg = typeArgs.get(i);
            Tree argTree = typeArgTrees.get(i);
            Tree wildcardTree = withoutAnnotations(argTree);
            if (TypesUtils.isCapturedTypeVariable(typeArg.getUnderlyingType())
                    && wildcardTree instanceof WildcardTree) {
                // The type of a cast is capture converted, so the type argument for a wildcard
                // tree is a captured type variable, whose bounds do not correspond to the
                // written ones. Validate the written wildcard as the type of its own tree:
                // check that it is structurally valid, as for conflicting qualifiers, and its
                // bounds against each other and the type arguments written in its bound.
                // Standardize its dependent-type expressions first, as for the type of a cast,
                // so that "map" and "this.map" are the same.
                AnnotatedTypeMirror wildcardType =
                        atypeFactory.getAnnotatedTypeFromTypeTree(argTree);
                List<DiagMessage> diagMessages = isValidStructurally(wildcardType);
                if (!diagMessages.isEmpty()) {
                    for (DiagMessage d : diagMessages) {
                        checker.report(argTree, d);
                    }
                    isValid = false;
                    continue;
                }
                visitor.getTypeFactory()
                        .getDependentTypesHelper()
                        .atExpression(wildcardType, (ExpressionTree) wildcardTree);
                scan(wildcardType, argTree);
            } else {
                scan(typeArg, argTree);
            }
        }
    }

    /**
     * Visits the type parameters of a class tree.
     *
     * @param type type of {@code tree}
     * @param tree a class tree
     */
    protected void visitClassTypeParameters(AnnotatedDeclaredType type, ClassTree tree) {
        for (int i = 0, size = type.getTypeArguments().size(); i < size; i++) {
            AnnotatedTypeVariable typeParameter =
                    (AnnotatedTypeVariable) type.getTypeArguments().get(i);
            TypeParameterTree typeParameterTree = tree.getTypeParameters().get(i);
            scan(typeParameter, typeParameterTree);
        }
    }

    /**
     * Visits type parameter bounds.
     *
     * @param typeParameter type of {@code typeParameterTree}
     * @param typeParameterTree a type parameter tree
     */
    protected void visitTypeParameterBounds(
            AnnotatedTypeVariable typeParameter, TypeParameterTree typeParameterTree) {
        List<? extends Tree> boundTrees = typeParameterTree.getBounds();
        if (boundTrees.size() == 1) {
            scan(typeParameter.getUpperBound(), boundTrees.get(0));
        } else if (boundTrees.isEmpty()) {
            // The upper bound is implicitly Object
            scan(typeParameter.getUpperBound(), typeParameterTree);
        } else {
            AnnotatedIntersectionType intersectionType =
                    (AnnotatedIntersectionType) typeParameter.getUpperBound();
            for (int j = 0; j < intersectionType.getBounds().size(); j++) {
                scan(intersectionType.getBounds().get(j), boundTrees.get(j));
            }
        }
    }

    /**
     * If {@code tree} has a {@link ParameterizedTypeTree}, then the tree and its type is returned.
     * Otherwise null and {@code type} are returned.
     *
     * @param tree tree to search
     * @param type type to return if no {@code ParameterizedTypeTree} is found
     * @return if {@code tree} has a {@code ParameterizedTypeTree}, then returns the tree and its
     *     type. Otherwise, returns null and {@code type}.
     */
    private Pair<@Nullable ParameterizedTypeTree, AnnotatedDeclaredType>
            extractParameterizedTypeTree(Tree tree, AnnotatedDeclaredType type) {
        ParameterizedTypeTree typeargtree = null;

        switch (tree.getKind()) {
            case VARIABLE:
                Tree lt = ((VariableTree) tree).getType();
                if (lt instanceof ParameterizedTypeTree) {
                    typeargtree = (ParameterizedTypeTree) lt;
                } else {
                    // System.out.println("Found a: " + lt);
                }
                break;
            case PARAMETERIZED_TYPE:
                typeargtree = (ParameterizedTypeTree) tree;
                break;
            case NEW_CLASS:
                NewClassTree nct = (NewClassTree) tree;
                ExpressionTree nctid = nct.getIdentifier();
                // The type arguments written for an anonymous class are those of its extends or
                // implements clause, which BaseTypeVisitor#processClassTree validates.
                if (nctid instanceof ParameterizedTypeTree && nct.getClassBody() == null) {
                    typeargtree = (ParameterizedTypeTree) nctid;
                }
                break;
            case ANNOTATED_TYPE:
                AnnotatedTypeTree tr = (AnnotatedTypeTree) tree;
                ExpressionTree undtr = tr.getUnderlyingType();
                if (undtr instanceof ParameterizedTypeTree) {
                    typeargtree = (ParameterizedTypeTree) undtr;
                } else if (undtr instanceof IdentifierTree) {
                    // @Something D -> Nothing to do
                } else {
                    // TODO: add more test cases to ensure that nested types are
                    // handled correctly,
                    // e.g. @Nullable() List<@Nullable Object>[][]
                    Pair<ParameterizedTypeTree, AnnotatedDeclaredType> p =
                            extractParameterizedTypeTree(undtr, type);
                    typeargtree = p.first;
                    type = p.second;
                }
                break;
            case IDENTIFIER:
            case ARRAY_TYPE:
            case NEW_ARRAY:
            case MEMBER_SELECT:
            case UNBOUNDED_WILDCARD:
            case EXTENDS_WILDCARD:
            case SUPER_WILDCARD:
            case TYPE_PARAMETER:
                // Nothing to do.
                break;
            case METHOD:
                // If a MethodTree is passed, it's just the return type that is validated.
                // See BaseTypeVisitor#validateTypeOf.
                MethodTree methodTree = (MethodTree) tree;
                if (methodTree.getReturnType() instanceof ParameterizedTypeTree) {
                    typeargtree = (ParameterizedTypeTree) methodTree.getReturnType();
                }
                break;
            case TYPE_CAST:
                // BaseTypeVisitor#visitTypeCast validates the cast, whose type has the type
                // arguments written in the cast's type.
                return extractParameterizedTypeTree(((TypeCastTree) tree).getType(), type);
            default:
                // The parameterized type is the result of some expression tree.
                // No need to do anything further.
                break;
        }

        return Pair.of(typeargtree, type);
    }

    @Override
    public Void visitUnion(AnnotatedUnionType type, Tree tree) {
        // If the union type is a top-level type, then so is each alternative.
        boolean checkAlternatives = checkTopLevelDeclaredOrPrimitiveType;
        for (AnnotatedDeclaredType alternative : type.getAlternatives()) {
            checkTopLevelDeclaredOrPrimitiveType = checkAlternatives;
            scan(alternative, tree);
        }
        return null;
    }

    @Override
    @SuppressWarnings(
            "signature:argument.type.incompatible") // PrimitiveType.toString(): @PrimitiveType
    public Void visitPrimitive(AnnotatedPrimitiveType type, Tree tree) {
        if (!checkTopLevelDeclaredOrPrimitiveType
                || checker.shouldSkipUses(type.getUnderlyingType().toString())) {
            return super.visitPrimitive(type, tree);
        }

        if (!visitor.isValidUse(type, tree)) {
            reportInvalidAnnotationsOnUse(type, tree);
        }

        return super.visitPrimitive(type, tree);
    }

    @Override
    public Void visitArray(AnnotatedArrayType type, Tree tree) {
        AnnotatedTypeMirror comp = AnnotatedTypes.innerMostType(type);

        if (comp.getKind() == TypeKind.DECLARED
                && checker.shouldSkipUses(
                        ((AnnotatedDeclaredType) comp).getUnderlyingType().asElement())) {
            return scan(type.getComponentType(), componentTypeTree(tree));
        }

        if (!visitor.isValidUse(type, tree)) {
            reportInvalidAnnotationsOnUse(type, tree);
        }

        return scan(type.getComponentType(), componentTypeTree(tree));
    }

    @Override
    public Void visitIntersection(AnnotatedIntersectionType type, Tree tree) {
        Tree typeTree = writtenTypeTree(tree);
        if (!(typeTree instanceof IntersectionTypeTree)) {
            return super.visitIntersection(type, tree);
        }
        if (hasVisited(type)) {
            return getVisited(type);
        }
        markVisited(type, defaultResult);
        // Scan each bound of the target type of a cast with its own tree, so that the type
        // arguments written in it, as in `(List<String> & Serializable) x`, are checked.
        List<? extends Tree> boundTrees = ((IntersectionTypeTree) typeTree).getBounds();
        List<AnnotatedTypeMirror> bounds = type.getBounds();
        assert bounds.size() == boundTrees.size()
                : "size mismatch for bounds: " + type + " and " + typeTree;
        for (int i = 0; i < bounds.size(); i++) {
            scan(bounds.get(i), boundTrees.get(i));
        }
        return null;
    }

    /**
     * Returns the tree of the component type of the array type that {@code tree} is validated with.
     * Scanning the component type with its own tree keeps the type and the tree in correspondence,
     * so that the type arguments written in the component type, as in {@code List<String>[]} or
     * {@code Outer<String>.Inner[]}, are checked against their bounds.
     *
     * @param tree the tree that an array type is validated with
     * @return the tree of the component type; {@code tree} itself if it does not write the array
     *     type, as an expression does
     */
    private static Tree componentTypeTree(Tree tree) {
        Tree typeTree = writtenTypeTree(tree);
        return typeTree instanceof ArrayTypeTree ? ((ArrayTypeTree) typeTree).getType() : tree;
    }

    /**
     * Validates the type arguments of the explicitly-written enclosing types of a declared type,
     * for example the {@code Outer<...>} part of a qualified type {@code Outer<...>.Inner}.
     *
     * <p>{@link #visitDeclared} and {@link AnnotatedTypeScanner#visitDeclared} only reach a
     * declared type's own direct type arguments. An enclosing type's type arguments live inside a
     * {@link MemberSelectTree} and, without this method, are never checked against the enclosing
     * type parameters' bounds: {@code Outer<@NonNull String>.Inner} would be accepted even when
     * {@code @NonNull String} violates the bound of {@code Outer}'s type parameter, whereas the
     * same argument in the non-enclosing position {@code Outer<@NonNull String>} is rejected.
     *
     * <p>This method walks the enclosing-type/qualifier chain outward and runs {@link
     * #visitParameterizedType} and {@link #scanTypeArguments} on each enclosing type that is
     * written with explicit type arguments (a {@link ParameterizedTypeTree}). Enclosing types
     * written without type arguments (raw types, or an inner type named by a simple identifier with
     * the enclosing arguments left implicit) have no argument tree to check and are skipped,
     * matching the direct-position behavior.
     *
     * <p>For most tree shapes, each enclosing type checked is read off {@code type}'s own
     * enclosing-type chain ({@link AnnotatedDeclaredType#getEnclosingType()}), matching the
     * qualifier chain in the tree level for level. There are two exceptions, for which an enclosing
     * type checked is instead derived directly from its own written tree via {@link
     * AnnotatedTypeFactory#getAnnotatedTypeFromTypeTree}:
     *
     * <ul>
     *   <li>An unqualified class instance creation (e.g. {@code new Outer<...>.Inner()}): there,
     *       {@code type}'s enclosing type is the *receiver* used to viewpoint-adapt the constructor
     *       invocation (see {@link AnnotatedTypeFactory#getConstructorReceiverType}), which need
     *       not be, and need not carry the annotations of, the type actually written in the {@code
     *       new} expression. This applies to every enclosing type.
     *   <li>A member class that the tree names through a subclass of the class that declares it
     *       (e.g. {@code Outer<...>.Sub<...>.Inner} for an {@code Inner} declared in a superclass
     *       {@code Super<T>} of {@code Sub}): there, {@code type}'s enclosing type is {@code
     *       Super<...>}, which has neither the type arguments nor the enclosing types that the tree
     *       writes. This applies from the level of {@code Sub} outward.
     * </ul>
     *
     * @param type the declared type whose enclosing types should be validated
     * @param tree the tree for {@code type}; besides a type-use tree, this may also be a {@link
     *     MethodTree} (return type validation, see {@link BaseTypeVisitor#validateTypeOf}) or a
     *     {@link NewClassTree} (the instantiated type), matching what {@link
     *     #extractParameterizedTypeTree} accepts
     */
    private void validateEnclosingTypeArgs(AnnotatedDeclaredType type, Tree tree) {
        if (type.getEnclosingType() == null) {
            return;
        }

        // For `outer.new Inner() {}`, javac creates the superclass tree `Outer<...>.Inner` of the
        // anonymous class from the Java type of `outer`, without annotations. The enclosing types
        // that are written in `new Outer<...>.Inner() {}` are validated with the NewClassTree.
        TreePath path = visitor.getCurrentPath();
        if (path.getLeaf() instanceof ClassTree
                && path.getParentPath().getLeaf() instanceof NewClassTree) {
            @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
            boolean isSuperclass = ((ClassTree) path.getLeaf()).getExtendsClause() == tree;
            if (isSuperclass) {
                return;
            }
        }

        // An unqualified `new Outer<...>.Inner()` has no enclosing expression to supply a receiver
        // for viewpoint adaptation; `type`'s enclosing type is then some other applicable receiver
        // (e.g. the type of an enclosing `this`), not the type written in the `new` expression.
        boolean unqualifiedNewClass =
                tree instanceof NewClassTree
                        && ((NewClassTree) tree).getEnclosingExpression() == null;

        // Unwrap the tree down to the tree that actually names the type: take the written type
        // tree, then drop a top-level ParameterizedTypeTree's own type arguments to reach the
        // (possibly qualified) name.
        Tree nameTree = writtenTypeTree(tree);
        // A constructor has no written return type, and neither does a lambda parameter without a
        // declared type.
        if (nameTree == null) {
            return;
        }
        if (nameTree instanceof ParameterizedTypeTree) {
            nameTree = withoutAnnotations(((ParameterizedTypeTree) nameTree).getType());
        }

        // The scan of a declared type also visits its enclosing type, passing the same tree. Then
        // `type` is an enclosing type of the type that the tree names, and the levels of `type`'s
        // enclosing-type chain do not correspond to the levels of the tree's qualifier chain. The
        // visit of the type that the tree names validates the whole chain, so do nothing here.
        Element typeElement = type.getUnderlyingType().asElement();
        Element namedElement = TreeUtils.elementFromTree(nameTree);
        for (Element enclosingElement =
                        namedElement == null ? null : namedElement.getEnclosingElement();
                enclosingElement != null;
                enclosingElement = enclosingElement.getEnclosingElement()) {
            if (enclosingElement.equals(typeElement)) {
                return;
            }
        }

        // Walk outward through the qualifier chain, validating each enclosing type that is written
        // with explicit type arguments.
        AnnotatedDeclaredType enclosing = unqualifiedNewClass ? null : type.getEnclosingType();
        while (nameTree instanceof MemberSelectTree) {
            ExpressionTree enclosingTree = ((MemberSelectTree) nameTree).getExpression();
            if (enclosing != null) {
                // This is null from the level on at which the tree names an inherited member
                // class through a subclass.
                enclosing = asClassOfTree(enclosing, enclosingTree);
            }
            if (enclosingTree instanceof ParameterizedTypeTree) {
                ParameterizedTypeTree enclosingParamTree = (ParameterizedTypeTree) enclosingTree;
                AnnotatedDeclaredType enclosingType =
                        enclosing != null
                                ? enclosing
                                : (AnnotatedDeclaredType)
                                        atypeFactory.getAnnotatedTypeFromTypeTree(
                                                enclosingParamTree);
                visitParameterizedType(enclosingType, enclosingParamTree);
                scanTypeArguments(
                        enclosingType,
                        enclosingParamTree,
                        checker.shouldSkipUses(enclosingType.getUnderlyingType().asElement()));
                nameTree = enclosingParamTree.getType();
            } else {
                // A raw or simple-name enclosing type has no argument tree to validate.
                nameTree = enclosingTree;
            }
            // An annotation on the simple name of an enclosing type, as `@Anno` in
            // `Outer<...>.@Anno Mid<...>.Inner`, wraps the qualified name `Outer<...>.Mid`.
            nameTree = withoutAnnotations(nameTree);
            if (enclosing != null) {
                enclosing = enclosing.getEnclosingType();
            }
        }
    }

    /**
     * Returns the type tree that is written for the type that {@code tree} is validated with,
     * without its top-level annotations: the type of a {@link VariableTree}, the return type of a
     * {@link MethodTree}, the instantiated type of a {@link NewClassTree}, the target type of a
     * {@link TypeCastTree}, or the underlying type of an {@link AnnotatedTypeTree}. Any other tree
     * is returned as it is.
     *
     * @param tree a tree that a type is validated with
     * @return the type tree written in {@code tree}, without its top-level annotations; null if
     *     {@code tree} is a declaration that has no written type, such as a constructor or an
     *     implicitly typed lambda parameter
     */
    private static @Nullable Tree writtenTypeTree(Tree tree) {
        Tree typeTree = tree;
        while (typeTree != null) {
            if (typeTree instanceof VariableTree) {
                typeTree = ((VariableTree) typeTree).getType();
            } else if (typeTree instanceof AnnotatedTypeTree) {
                typeTree = ((AnnotatedTypeTree) typeTree).getUnderlyingType();
            } else if (typeTree instanceof MethodTree) {
                typeTree = ((MethodTree) typeTree).getReturnType();
            } else if (typeTree instanceof NewClassTree) {
                typeTree = ((NewClassTree) typeTree).getIdentifier();
            } else if (typeTree instanceof TypeCastTree) {
                typeTree = ((TypeCastTree) typeTree).getType();
            } else {
                break;
            }
        }
        return typeTree;
    }

    /**
     * Returns the type tree that {@code tree} annotates, or {@code tree} itself if it is not an
     * {@link AnnotatedTypeTree}.
     *
     * @param tree a tree
     * @return {@code tree} without the annotations of an {@link AnnotatedTypeTree}
     */
    private static Tree withoutAnnotations(Tree tree) {
        return tree instanceof AnnotatedTypeTree
                ? ((AnnotatedTypeTree) tree).getUnderlyingType()
                : tree;
    }

    /**
     * Returns {@code enclosing} as the class that {@code enclosingTree} names. The two differ for a
     * member class that is inherited from a superclass: javac writes the type of an implicitly
     * typed lambda parameter whose type is {@code Sub<Integer, String>.Inner}, for an {@code Inner}
     * declared in {@code Super<T>}, as {@code Super<String>.Inner}, while the enclosing type of the
     * annotated type is still {@code Sub<Integer, String>}. Viewing it as {@code Super<String>}
     * keeps its annotations and aligns its type arguments and enclosing types with the tree.
     *
     * <p>Conversely, for a written {@code Outer<String>.Sub<String>.Inner}, the enclosing type of
     * the annotated type is the class that declares {@code Inner}, {@code Super<String>}, while the
     * tree names its subclass {@code Sub}; then this method returns null.
     *
     * @param enclosing an enclosing type of the type that a type tree names
     * @param enclosingTree the qualifier of the type tree at the level of {@code enclosing}
     * @return {@code enclosing} as the class that {@code enclosingTree} names, {@code enclosing}
     *     itself if it is that class or the class cannot be determined, or null if that class is
     *     not a superclass of {@code enclosing}
     */
    private @Nullable AnnotatedDeclaredType asClassOfTree(
            AnnotatedDeclaredType enclosing, ExpressionTree enclosingTree) {
        TypeElement treeClass = TypesUtils.getTypeElement(TreeUtils.typeOf(enclosingTree));
        if (treeClass == null || enclosing.getUnderlyingType().asElement().equals(treeClass)) {
            return enclosing;
        }
        if (!TypesUtils.isErasedSubtype(
                enclosing.getUnderlyingType(),
                treeClass.asType(),
                atypeFactory.getProcessingEnv().getTypeUtils())) {
            return null;
        }
        AnnotatedDeclaredType superType = atypeFactory.getAnnotatedType(treeClass).asUse();
        return AnnotatedTypes.asSuper(atypeFactory, enclosing, superType);
    }

    /**
     * Checks that the annotations on the type arguments supplied to a type or a method invocation
     * are within the bounds of the type variables as declared, and issues the
     * "type.argument.type.incompatible" error if they are not.
     *
     * @param type the type to check
     * @param tree the type's tree
     */
    protected Void visitParameterizedType(AnnotatedDeclaredType type, ParameterizedTypeTree tree) {
        // System.out.printf("TypeValidator.visitParameterizedType: type: %s, tree: %s%n", type,
        // tree);

        if (TreeUtils.isDiamondTree(tree)) {
            return null;
        }

        TypeElement element = (TypeElement) type.getUnderlyingType().asElement();
        if (checker.shouldSkipUses(element)) {
            return null;
        }

        AnnotatedDeclaredType capturedType =
                (AnnotatedDeclaredType) atypeFactory.applyCaptureConversion(type);
        List<AnnotatedTypeParameterBounds> bounds =
                atypeFactory.typeVariablesFromUse(capturedType, element);

        // A type argument outside its bounds is reported, but does not make the type invalid:
        // the type is well-formed, so the checks that compare it still run. See
        // BaseTypeVisitor#validateType.
        visitor.checkTypeArguments(
                tree,
                bounds,
                capturedType.getTypeArguments(),
                tree.getTypeArguments(),
                element.getSimpleName(),
                element.getTypeParameters());

        @SuppressWarnings(
                "interning:not.interned") // applyCaptureConversion returns the passed type if type
        // does not have wildcards.
        boolean hasCapturedTypeVariables = capturedType != type;
        if (!hasCapturedTypeVariables) {
            return null;
        }

        checkCapturedWildcardBounds(type, capturedType, tree);
        checkExplicitSuperBoundWildcards(type, capturedType, tree);

        return null;
    }

    /**
     * Rechecks, for every wildcard type argument whose capture is a captured type variable, that
     * the upper bound of the captured type variable is a subtype of the extends bound of the
     * wildcard, and issues the "type.argument.type.incompatible" error if it is not.
     *
     * <p>For most captured type variables, this will trivially hold, as capturing incorporated the
     * extends bound of the wildcard into the upper bound of the type variable. This will fail if
     * the bound and the wildcard have generic types and there is no appropriate glb, in which case
     * the two bounds have contradictory requirements and no type can satisfy both.
     *
     * <p>Checkers with a nonstandard subtyping relationship (where this recheck can spuriously fail
     * even though capture conversion itself succeeded) may override this method to do nothing.
     *
     * @param type the (possibly unconverted) parameterized type being validated
     * @param capturedType {@code type} after capture conversion
     * @param tree the tree for {@code type}
     */
    protected void checkCapturedWildcardBounds(
            AnnotatedDeclaredType type,
            AnnotatedDeclaredType capturedType,
            ParameterizedTypeTree tree) {
        TypeElement element = (TypeElement) type.getUnderlyingType().asElement();

        // Check that the extends bound of the captured type variable is a subtype of the
        // extends bound of the wildcard.
        int numTypeArgs = capturedType.getTypeArguments().size();
        // First create a mapping from captured type variable to its wildcard.
        Map<TypeVariable, AnnotatedTypeMirror> typeVarToWildcard =
                ArrayMap.newArrayMapOrHashMap(numTypeArgs);
        for (int i = 0; i < numTypeArgs; i++) {
            AnnotatedTypeMirror captureTypeArg = capturedType.getTypeArguments().get(i);
            if (TypesUtils.isCapturedTypeVariable(captureTypeArg.getUnderlyingType())
                    && type.getTypeArguments().get(i).getKind() == TypeKind.WILDCARD) {
                AnnotatedTypeVariable capturedTypeVar = (AnnotatedTypeVariable) captureTypeArg;
                AnnotatedWildcardType wildcard =
                        (AnnotatedWildcardType) type.getTypeArguments().get(i);
                typeVarToWildcard.put(capturedTypeVar.getUnderlyingType(), wildcard);
            }
        }

        for (int i = 0; i < numTypeArgs; i++) {
            if (type.getTypeArguments().get(i).getKind() != TypeKind.WILDCARD) {
                continue;
            }
            AnnotatedTypeMirror captureTypeArg = capturedType.getTypeArguments().get(i);
            AnnotatedWildcardType wildcard = (AnnotatedWildcardType) type.getTypeArguments().get(i);
            if (!TypesUtils.isCapturedTypeVariable(captureTypeArg.getUnderlyingType())) {
                continue;
            }
            AnnotatedTypeVariable capturedTypeVar = (AnnotatedTypeVariable) captureTypeArg;
            AnnotatedTypeMirror upperBound = capturedTypeVar.getUpperBound();
            AnnotatedTypeMirror captureTypeVarUB;
            if (upperBound.getKind() == TypeKind.TYPEVAR
                    && typeVarToWildcard.containsKey(upperBound.getUnderlyingType())
                    && withoutAnnotations(tree.getTypeArguments().get(i)).getKind()
                            == Tree.Kind.EXTENDS_WILDCARD) {
                // The upper bound is the capture of another wildcard, as for X in
                // C<? extends @NonNull Object, ?> with C<X extends Y, Y>. Its annotations are
                // those of the greatest lower bound with the extends bound of the wildcard, which
                // replacing it with its wildcard would lose, and comparing it with the extends
                // bound compares its bounds.
                captureTypeVarUB = upperBound;
            } else {
                // Substitute the captured type variables with their wildcards. Without
                // this, the isSubtype check crashes because wildcards aren't comparable
                // with type variables.
                captureTypeVarUB =
                        atypeFactory
                                .getTypeVarSubstitutor()
                                .substituteWithoutCopyingTypeArguments(
                                        typeVarToWildcard, upperBound);
            }
            if (!atypeFactory
                    .getTypeHierarchy()
                    .isSubtype(captureTypeVarUB, wildcard.getExtendsBound())) {
                // For most captured type variables, this will trivially hold, as capturing
                // incorporated the extends bound of the wildcard into the upper bound of the
                // type variable.
                // This will fail if the bound and the wildcard have generic types and there is
                // no appropriate GLB.
                // This issues an error for types that cannot be satisfied, because the two
                // bounds have contradictory requirements.
                checker.reportError(
                        tree.getTypeArguments().get(i),
                        "type.argument.type.incompatible",
                        element.getTypeParameters().get(i),
                        element.getSimpleName(),
                        wildcard.getExtendsBound(),
                        capturedTypeVar.getUpperBound());
            }
        }
    }

    /**
     * Checks, for every wildcard type argument whose capture is not itself a captured type
     * variable, the special case described by JDK-8054309: if the super bound of the wildcard is
     * the same as the upper bound of the type parameter, then javac uses the bound rather than
     * creating a fresh type variable. (See https://bugs.openjdk.org/browse/JDK-8054309.) If the
     * collapsed type argument is a declared type and the bounds' annotations differ, {@link
     * AnnotatedTypeFactory#applyCaptureConversion} creates the type variable javac did not, so the
     * capture is a captured type variable and this method does not check it. If the collapsed type
     * argument is a type variable, as for {@code Gen<F, ? super F>} with {@code Gen<T, S extends
     * T>}, the Checker Framework uses the annotations on the super bound of the wildcard and
     * ignores the annotations on the extends bound. This method issues the
     * "type.invalid.super.wildcard" error if the annotations on the extends bound are not the same
     * as the annotations on the super bound.
     *
     * @param type the (possibly unconverted) parameterized type being validated
     * @param capturedType {@code type} after capture conversion
     * @param tree the tree for {@code type}
     */
    private void checkExplicitSuperBoundWildcards(
            AnnotatedDeclaredType type,
            AnnotatedDeclaredType capturedType,
            ParameterizedTypeTree tree) {
        int numTypeArgs = capturedType.getTypeArguments().size();
        for (int i = 0; i < numTypeArgs; i++) {
            if (type.getTypeArguments().get(i).getKind() != TypeKind.WILDCARD) {
                continue;
            }
            AnnotatedTypeMirror captureTypeArg = capturedType.getTypeArguments().get(i);
            AnnotatedWildcardType wildcard = (AnnotatedWildcardType) type.getTypeArguments().get(i);
            if (TypesUtils.isCapturedTypeVariable(captureTypeArg.getUnderlyingType())) {
                continue;
            }
            if (AnnotatedTypes.hasExplicitSuperBound(wildcard)) {
                // If the super bound of the wildcard is the same as the upper bound of the
                // type parameter, then javac uses the bound rather than creating a fresh
                // type variable.
                // (See https://bugs.openjdk.org/browse/JDK-8054309.)
                // If the bounds' annotations differ, applyCaptureConversion re-creates the type
                // variable for a wildcard that collapsed to a declared type, so this can only
                // fail for one that collapsed to a type variable. The Checker Framework uses the
                // annotations on its super bound and ignores those on its extends bound, so
                // issue an error if they are not the same.
                TypeHierarchy typeHierarchy = atypeFactory.getTypeHierarchy();
                if (!typeHierarchy.isSubtypeShallowEffective(
                                wildcard.getSuperBound(), wildcard.getExtendsBound())
                        || !typeHierarchy.isSubtypeShallowEffective(
                                wildcard.getExtendsBound(), wildcard.getSuperBound())) {
                    checker.reportError(
                            tree.getTypeArguments().get(i),
                            "type.invalid.super.wildcard",
                            wildcard.getExtendsBound(),
                            wildcard.getSuperBound());
                }
            }
        }
    }

    @Override
    public Void visitTypeVariable(AnnotatedTypeVariable type, Tree tree) {
        if (hasVisited(type)) {
            return getVisited(type);
        }

        if (type.isDeclaration()) {
            validateTypeParameterTargetLocations(type, tree);
            if (!areBoundsValid(type.getUpperBound(), type.getLowerBound())) {
                reportInvalidBounds(type, tree);
            }
        }
        AnnotatedTypeVariable useOfTypeVar = type.asUse();
        if (tree instanceof TypeParameterTree) {
            TypeParameterTree typeParameterTree = (TypeParameterTree) tree;
            markVisited(useOfTypeVar, defaultResult);
            visitTypeParameterBounds(useOfTypeVar, typeParameterTree);
            markVisited(useOfTypeVar, defaultResult);
            return null;
        }
        return super.visitTypeVariable(useOfTypeVar, tree);
    }

    @Override
    public Void visitWildcard(AnnotatedWildcardType type, Tree tree) {
        if (hasVisited(type)) {
            return getVisited(type);
        }

        validateWildcardTargetLocations(type, tree);
        if (!areBoundsValid(type.getExtendsBound(), type.getSuperBound())) {
            reportInvalidBounds(type, tree);
        }

        // Scan the explicitly written bound with its own tree, so that the type and the tree
        // correspond and the type arguments written in the bound, as in `? extends List<String>`
        // or `? super Outer<String>.Inner`, are checked against their bounds. The other bound is
        // not written; it is scanned with the wildcard's tree, like both bounds of `?`.
        Tree extendsBoundTree = tree;
        Tree superBoundTree = tree;
        Tree wildcardTree = withoutAnnotations(tree);
        if (wildcardTree.getKind() == Tree.Kind.EXTENDS_WILDCARD) {
            extendsBoundTree = ((WildcardTree) wildcardTree).getBound();
        } else if (wildcardTree.getKind() == Tree.Kind.SUPER_WILDCARD) {
            superBoundTree = ((WildcardTree) wildcardTree).getBound();
        }
        markVisited(type, defaultResult);
        scan(type.getExtendsBound(), extendsBoundTree);
        scan(type.getSuperBound(), superBoundTree);
        return null;
    }

    /**
     * Validates whether the qualifiers on the tree are at the correct type-use locations, as
     * specified by the meta-annotation {@link org.checkerframework.framework.qual.TargetLocations}.
     *
     * <p>More specifically, this method only checks qualifiers on a VariableTree and thus checks
     * for the following type-use locations: FIELD, LOCAL_VARIABLE, RESOURCE_VARIABLE,
     * EXCEPTION_PARAMETER, PARAMETER, RECEIVER and CONSTRUCTOR_RESULT.
     *
     * <p>The other two validate methods achieve the same goal but perform checks on different trees
     * and different type-use locations. This separation exists because variables can automatically
     * infer their type-use location from their {@link javax.lang.model.element.ElementKind}. By
     * contrast, other constructs (like method returns or type bounds) have context-dependent
     * locations that must be explicitly provided by the caller, and wildcards do not have an
     * element. See {@link #validateTargetLocation(AnnotatedTypeMirror, Tree, TypeUseLocation)} and
     * {@link #validateWildcardTargetLocations(AnnotatedWildcardType, Tree)}.
     *
     * @param type the type of the tree
     * @param tree the tree whose qualifiers are to be validated
     * @see #validateTargetLocation(AnnotatedTypeMirror, Tree, TypeUseLocation)
     * @see #validateWildcardTargetLocations(AnnotatedWildcardType, Tree)
     */
    @Override
    public void validateVariableTargetLocation(AnnotatedTypeMirror type, Tree tree) {
        if (ignoreTargetLocations || noQualHasTargetLocations) {
            return;
        }
        Element element = TreeUtils.elementFromTree(tree);

        if (element != null) {
            // A pattern variable is a local variable (JLS 6.3.1).
            ElementKind elemKind =
                    ElementUtils.isBindingVariable(element)
                            ? ElementKind.LOCAL_VARIABLE
                            : element.getKind();
            // TypeUseLocation.java doesn't have ENUM type use location right now.
            for (AnnotationMirror am : type.getAnnotations()) {
                List<TypeUseLocation> locations =
                        qualAllowedLocations.get(AnnotationUtils.annotationName(am));
                if (locations == null || locations.contains(TypeUseLocation.ALL)) {
                    continue;
                }
                boolean issueError = true;
                switch (elemKind) {
                    case LOCAL_VARIABLE:
                        if (locations.contains(TypeUseLocation.LOCAL_VARIABLE)) {
                            issueError = false;
                        }
                        break;
                    case EXCEPTION_PARAMETER:
                        if (locations.contains(TypeUseLocation.EXCEPTION_PARAMETER)) {
                            issueError = false;
                        }
                        break;
                    case PARAMETER:
                        if (InternalUtils.isThisName(((VariableTree) tree).getName())) {
                            if (locations.contains(TypeUseLocation.RECEIVER)) {
                                issueError = false;
                            }
                        } else {
                            if (locations.contains(TypeUseLocation.PARAMETER)) {
                                issueError = false;
                            }
                        }
                        break;
                    case RESOURCE_VARIABLE:
                        if (locations.contains(TypeUseLocation.RESOURCE_VARIABLE)) {
                            issueError = false;
                        }
                        break;
                    case FIELD:
                        if (locations.contains(TypeUseLocation.FIELD)) {
                            issueError = false;
                        }
                        break;
                    case ENUM_CONSTANT:
                        if (locations.contains(TypeUseLocation.FIELD)
                                || locations.contains(TypeUseLocation.CONSTRUCTOR_RESULT)) {
                            issueError = false;
                        }
                        break;
                    default:
                        throw new BugInCF("Location not matched");
                }
                if (issueError) {
                    checker.reportError(
                            tree,
                            "type.invalid.annotations.on.location",
                            am.toString(),
                            element.getKind().name());
                }
            }
        }
    }

    /**
     * Validates whether the qualifiers on the type parameter bounds are at the correct type-use
     * locations, as specified by the meta-annotation {@link
     * org.checkerframework.framework.qual.TargetLocations}.
     *
     * <p>More specifically, this method checks qualifiers on a TypeParameterTree for the {@link
     * TypeUseLocation#UPPER_BOUND} and {@link TypeUseLocation#LOWER_BOUND} locations.
     *
     * @param type the type variable declaration whose bounds are to be validated
     * @param tree the tree of this type parameter
     * @see #validateWildcardTargetLocations(AnnotatedWildcardType, Tree)
     * @see #validateVariableTargetLocation(AnnotatedTypeMirror, Tree)
     * @see #validateTargetLocation(AnnotatedTypeMirror, Tree, TypeUseLocation)
     */
    protected void validateTypeParameterTargetLocations(AnnotatedTypeVariable type, Tree tree) {
        if (ignoreTargetLocations || noQualHasTargetLocations) {
            return;
        }

        for (AnnotationMirror am :
                annotationsDisallowedAtLocation(
                        type.getUpperBound(), TypeUseLocation.UPPER_BOUND)) {
            checker.reportError(
                    tree,
                    "type.invalid.annotations.on.location",
                    am.toString(),
                    TypeUseLocation.UPPER_BOUND.toString());
        }

        for (AnnotationMirror am :
                annotationsDisallowedAtLocation(
                        type.getLowerBound(), TypeUseLocation.LOWER_BOUND)) {
            checker.reportError(
                    tree,
                    "type.invalid.annotations.on.location",
                    am.toString(),
                    TypeUseLocation.LOWER_BOUND.toString());
        }
    }

    /**
     * Validates whether the qualifiers on the tree are at the correct type-use locations, as
     * specified by the meta-annotation {@link org.checkerframework.framework.qual.TargetLocations}.
     *
     * <p>This method checks qualifiers for context-dependent locations such as {@link
     * TypeUseLocation#CONSTRUCTOR_RESULT} and {@link TypeUseLocation#RETURN} on Method trees, or
     * other caller-specified locations.
     *
     * <p>The other validate methods achieve the same goal but perform checks on specific trees and
     * their associated type-use locations: {@link
     * #validateVariableTargetLocation(AnnotatedTypeMirror, Tree)}, {@link
     * #validateWildcardTargetLocations(AnnotatedWildcardType, Tree)}, and {@link
     * #validateTypeParameterTargetLocations(AnnotatedTypeVariable, Tree)}.
     *
     * @param type the type of the tree
     * @param tree the tree whose qualifiers are to be validated
     * @param required the required TypeUseLocation. If it is not present in the specification of
     *     the meta-annotation ({@link org.checkerframework.framework.qual.TargetLocations}), issue
     *     an error.
     * @see #validateVariableTargetLocation(AnnotatedTypeMirror, Tree)
     * @see #validateWildcardTargetLocations(AnnotatedWildcardType, Tree)
     * @see #validateTypeParameterTargetLocations(AnnotatedTypeVariable, Tree)
     */
    @Override
    public void validateTargetLocation(
            AnnotatedTypeMirror type, Tree tree, TypeUseLocation required) {
        if (ignoreTargetLocations || noQualHasTargetLocations) {
            return;
        }
        for (AnnotationMirror am : annotationsDisallowedAtLocation(type, required)) {
            checker.reportError(
                    tree,
                    "type.invalid.annotations.on.location",
                    am.toString(),
                    required.toString());
        }
    }

    /**
     * Returns the primary annotations on {@code type} that are not permitted at the given type-use
     * location, according to their {@link org.checkerframework.framework.qual.TargetLocations}
     * meta-annotation. A qualifier without a {@code TargetLocations} meta-annotation, or one that
     * lists {@link TypeUseLocation#ALL}, is permitted everywhere and is never returned.
     *
     * @param type the type whose primary annotations to check
     * @param required the type-use location at which {@code type} appears
     * @return the primary annotations on {@code type} that {@code required} does not permit
     * @see #annotationsDisallowedAtLocation(AnnotatedTypeMirror, Set)
     */
    private List<AnnotationMirror> annotationsDisallowedAtLocation(
            AnnotatedTypeMirror type, TypeUseLocation required) {
        List<AnnotationMirror> result = Collections.emptyList();
        for (AnnotationMirror am : type.getAnnotations()) {
            List<TypeUseLocation> locations =
                    qualAllowedLocations.get(AnnotationUtils.annotationName(am));
            if (locations == null || locations.contains(TypeUseLocation.ALL)) {
                continue;
            }
            if (!locations.contains(required)) {
                if (result.isEmpty()) {
                    result = new ArrayList<>(1);
                }
                result.add(am);
            }
        }
        return result;
    }

    /**
     * Returns the primary annotations on {@code type} that are not permitted at any of the given
     * type-use locations, according to their {@link
     * org.checkerframework.framework.qual.TargetLocations} meta-annotation. A qualifier without a
     * {@code TargetLocations} meta-annotation, or one that lists {@link TypeUseLocation#ALL}, is
     * permitted everywhere and is never returned.
     *
     * @param type the type whose primary annotations to check
     * @param allowedLocations the type-use locations {@code type} may be annotated at
     * @return the primary annotations on {@code type} that {@code allowedLocations} does not permit
     * @see #annotationsDisallowedAtLocation(AnnotatedTypeMirror, TypeUseLocation)
     */
    private List<AnnotationMirror> annotationsDisallowedAtLocation(
            AnnotatedTypeMirror type, Set<TypeUseLocation> allowedLocations) {
        List<AnnotationMirror> result = Collections.emptyList();
        for (AnnotationMirror am : type.getAnnotations()) {
            List<TypeUseLocation> locations =
                    qualAllowedLocations.get(AnnotationUtils.annotationName(am));
            if (locations == null || containsAny(locations, allowedLocations)) {
                continue;
            }
            if (result.isEmpty()) {
                result = new ArrayList<>(1);
            }
            result.add(am);
        }
        return result;
    }

    /**
     * Returns true if the effective annotations on the upperBound are above (or equal to) those on
     * the lowerBound.
     *
     * @param upperBound the upper bound to check
     * @param lowerBound the lower bound to check
     * @return true if the effective annotations on the upperBound are above (or equal to) those on
     *     the lowerBound
     */
    protected boolean areBoundsValid(
            AnnotatedTypeMirror upperBound, AnnotatedTypeMirror lowerBound) {
        AnnotationMirrorSet upperBoundAnnos =
                AnnotatedTypes.findEffectiveAnnotations(qualHierarchy, upperBound);
        AnnotationMirrorSet lowerBoundAnnos =
                AnnotatedTypes.findEffectiveAnnotations(qualHierarchy, lowerBound);

        if (upperBoundAnnos.size() == lowerBoundAnnos.size()) {
            return atypeFactory
                    .getTypeHierarchy()
                    .isSubtypeShallowEffective(lowerBound, upperBound);
        } else {
            // When upperBoundAnnos.size() != lowerBoundAnnos.size() one of the two bound types will
            // be reported as invalid.  Therefore, we do not do any other comparisons nor do we
            // report a bound.
            return true;
        }
    }

    /** The type-use locations permissible for wildcard super bounds. */
    private static final Set<TypeUseLocation> WILDCARD_SUPER_BOUND_LOCATIONS =
            EnumSet.of(
                    TypeUseLocation.ALL,
                    TypeUseLocation.LOWER_BOUND,
                    TypeUseLocation.IMPLICIT_LOWER_BOUND,
                    TypeUseLocation.EXPLICIT_LOWER_BOUND);

    /** The type-use locations permissible for wildcard extends bounds. */
    private static final Set<TypeUseLocation> WILDCARD_EXTENDS_BOUND_LOCATIONS =
            EnumSet.of(
                    TypeUseLocation.ALL,
                    TypeUseLocation.UPPER_BOUND,
                    TypeUseLocation.IMPLICIT_UPPER_BOUND,
                    TypeUseLocation.EXPLICIT_UPPER_BOUND);

    /**
     * Validates whether the qualifiers on the wildcard tree are at the correct type-use locations,
     * as specified by the meta-annotation {@link
     * org.checkerframework.framework.qual.TargetLocations}.
     *
     * <p>More specifically, this method only checks qualifiers on a WildcardTree and thus checks
     * for the following type-use locations: (EXPLICIT/IMPLICIT) LOWER_BOUND and (EXPLICIT/IMPLICIT)
     * UPPER_BOUND.
     *
     * <p>The other two validate methods achieve the same goal but perform checks on different trees
     * and different type-use locations. This separation exists because wildcards do not have an
     * element and determine their locations based on their bounds. By contrast, variables can
     * automatically infer their type-use location from their ElementKind, and other constructs have
     * context-dependent locations that must be explicitly provided by the caller. See {@link
     * #validateVariableTargetLocation(AnnotatedTypeMirror, Tree)} and {@link
     * #validateTargetLocation(AnnotatedTypeMirror, Tree, TypeUseLocation)}.
     *
     * @param type the type to check
     * @param tree the tree of this type
     * @see #validateVariableTargetLocation(AnnotatedTypeMirror, Tree)
     * @see #validateTargetLocation(AnnotatedTypeMirror, Tree, TypeUseLocation)
     */
    protected void validateWildcardTargetLocations(AnnotatedWildcardType type, Tree tree) {
        if (ignoreTargetLocations || noQualHasTargetLocations) {
            return;
        }

        List<AnnotationMirror> superDisallowed =
                annotationsDisallowedAtLocation(
                        type.getSuperBound(), WILDCARD_SUPER_BOUND_LOCATIONS);
        for (AnnotationMirror am : superDisallowed) {
            checker.reportError(
                    tree, "type.invalid.annotations.on.location", am.toString(), "SUPER_WILDCARD");
        }

        List<AnnotationMirror> extendsDisallowed =
                annotationsDisallowedAtLocation(
                        type.getExtendsBound(), WILDCARD_EXTENDS_BOUND_LOCATIONS);
        for (AnnotationMirror am : extendsDisallowed) {
            checker.reportError(
                    tree,
                    "type.invalid.annotations.on.location",
                    am.toString(),
                    "EXTENDS_WILDCARD");
        }
    }

    /**
     * Check whether the list contains any of the permitted locations.
     *
     * @param locations the locations to check
     * @param permitted the permitted locations
     * @return whether locations contains any of the permitted locations
     */
    private static boolean containsAny(
            List<TypeUseLocation> locations, Set<TypeUseLocation> permitted) {
        for (int i = 0, n = locations.size(); i < n; ++i) {
            if (permitted.contains(locations.get(i))) {
                return true;
            }
        }
        return false;
    }
}
