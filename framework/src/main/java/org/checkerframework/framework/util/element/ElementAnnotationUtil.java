package org.checkerframework.framework.util.element;

import com.sun.tools.javac.code.Attribute;
import com.sun.tools.javac.code.Attribute.TypeCompound;
import com.sun.tools.javac.code.TargetType;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.TypeAnnotationPosition;
import com.sun.tools.javac.code.TypeAnnotationPosition.TypePathEntry;
import com.sun.tools.javac.code.TypeAnnotationPosition.TypePathEntryKind;

import org.checkerframework.checker.formatter.qual.FormatMethod;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNullType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedUnionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.ElementAnnotationApplier;
import org.checkerframework.framework.type.QualifiedCopier;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.plumelib.util.StringsPlume;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.type.TypeKind;

/**
 * Utility methods for adding the annotations that are stored in an Element to the type that
 * represents that element (or a use of that Element). This class also contains package private
 * methods used by the ElementAnnotationAppliers that do most of the work.
 */
public class ElementAnnotationUtil {

    /**
     * For each type/element pair, add all of the annotations stored in Element to type. See apply
     * for more details.
     *
     * @param types the types to which we wish to apply element annotations
     * @param elements the elements that may contain annotations to apply. elements.size must ==
     *     types.size
     * @param typeFactory the type factory used to create the AnnotatedTypeMirrors contained by
     *     types
     */
    public static void applyAllElementAnnotations(
            List<? extends AnnotatedTypeMirror> types,
            List<? extends Element> elements,
            AnnotatedTypeFactory typeFactory) {
        if (types.size() != elements.size()) {
            throw new BugInCF(
                    "Number of types and elements don't match. "
                            + "types ( "
                            + StringsPlume.join(", ", types)
                            + " ) "
                            + "element ( "
                            + StringsPlume.join(", ", elements)
                            + " ) ");
        }

        for (int i = 0; i < types.size(); i++) {
            ElementAnnotationApplier.apply(types.get(i), elements.get(i), typeFactory);
        }
    }

    /**
     * When a declaration annotation is an alias for a type annotation, then the Checker Framework
     * may move the annotation before replacing it by the canonical version.
     *
     * <p>If the annotation is one of the Checker Framework compatibility annotations, for example
     * org.checkerframework.checker.nullness.compatqual.NonNullDecl, then it is interpreted as a
     * type annotation in the same location.
     *
     * @param type the type to annotate
     * @param annotations the annotations to add
     */
    @SuppressWarnings("interning:not.interned") // AST node comparison
    static void addDeclarationAnnotationsFromElement(
            AnnotatedTypeMirror type, List<? extends AnnotationMirror> annotations) {
        // The code here should be similar to
        // org.checkerframework.framework.type.TypeFromMemberVisitor.visitVariable
        // However, in this version, note that there is no check whether the annotation is a type
        // use annotation, using `AnnotationUtils.isTypeUseAnnotation`.
        // The declaration annotation could also be a type use annotation, but it appears as a
        // declaration annotation on the element, so treat it as a declaration annotation, unless it
        // is a Checker Framework annotation.
        AnnotatedTypeMirror innerType = AnnotatedTypes.innerMostType(type);
        if (innerType != type) {
            for (AnnotationMirror anno : annotations) {
                if (AnnotationUtils.annotationName(anno).startsWith("org.checkerframework")) {
                    // Always treat Checker Framework annotations as type annotations, even if they
                    // are declaration annotations.
                    innerType.addAnnotation(anno);
                } else {
                    // Declaration annotations apply to the outer type.
                    type.addAnnotation(anno);
                }
            }
        } else {
            type.addAnnotations(annotations);
        }
    }

    /**
     * Does expectedValues contain enumValue. This is just a linear search.
     *
     * @param enumValue value to search for, a needle
     * @param expectedValues values to search through, a haystack
     * @return true if enumValue is in expectedValues, false otherwise
     */
    static boolean contains(Object enumValue, Object[] expectedValues) {
        for (Object expected : expectedValues) {
            if (enumValue.equals(expected)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Use a map to partition annotations with the given TargetTypes into Lists, where each target
     * type is a key in the output map. Any annotation that does not have one of these target types
     * will be added to unmatched
     *
     * @param annos the collection of annotations to partition
     * @param unmatched a list to add annotations with unmatched target types to
     * @param targetTypes a list of target types to partition annos with
     * @return a map from targetType &rarr; List of Annotations that have that targetType
     */
    static Map<TargetType, List<TypeCompound>> partitionByTargetType(
            Collection<TypeCompound> annos,
            List<TypeCompound> unmatched,
            TargetType... targetTypes) {
        // EnumMap: TargetType is an enum, so lookup is an array index, not a hash.
        Map<TargetType, List<TypeCompound>> targetTypeToAnnos = new EnumMap<>(TargetType.class);
        for (TargetType targetType : targetTypes) {
            targetTypeToAnnos.put(targetType, new ArrayList<>());
        }

        for (TypeCompound anno : annos) {
            List<TypeCompound> annoSet = targetTypeToAnnos.get(anno.getPosition().type);
            if (annoSet != null) {
                annoSet.add(anno);
            } else if (unmatched != null) {
                unmatched.add(anno);
            }
        }

        return targetTypeToAnnos;
    }

    /**
     * A class used solely to annotate wildcards from Element annotations. Instances of
     * WildcardBoundAnnos are used to aggregate ALL annotations for a given Wildcard and then apply
     * them all at once in order to resolve the annotations in front of unbound wildcards.
     *
     * <p>Wildcard annotations are applied as follows:
     *
     * <ul>
     *   <li>a) If an Annotation is in front of a extends or super bounded wildcard, it applies to
     *       the bound that is NOT explicitly present. e.g.
     *       <pre>{@code
     * <@A ? extends Object> -- @A is placed on the super bound (Void)
     * <@B ? super CharSequence> -- @B is placed on the extends bound (probably Object)
     * }</pre>
     *   <li>b) If an Annotation is on a bound, it applies to that bound. E.g.
     *       <pre>{@code
     * <? extends @A Object> -- @A is placed on the extends bound (Object)
     * <? super @B CharSequence> -- @B is placed on the super bound (CharSequence)
     * }</pre>
     *   <li>c) If an Annotation is on an unbounded wildcard there are two subcases.
     *       <ul>
     *         <li>c.1 The user wrote the annotation explicitly -- these annotations apply to both
     *             bounds e.g. the user wrote
     *             <pre>{@code
     * <@C ?> -- the annotation is placed on the extends/super bounds
     * }</pre>
     *         <li>c.2 Previous calls to getAnnotatedType have annotated this wildcard with BOTH
     *             bounds e.g. the user wrote {@code <?>} but the checker framework added {@code <@C
     *             ? extends @D Object>} to the corresponding element.
     *             <pre>
     *             {@code <?> -- @C is placed on the lower bound and @D is placed on the upper bound
     *          This case is treated just like annotations in cases a/b.
     * }</pre>
     *       </ul>
     * </ul>
     */
    private static final class WildcardBoundAnnos {
        /** The wildcard type. */
        final AnnotatedWildcardType wildcard;

        /** The upper bound annotations. */
        final AnnotationMirrorSet upperBoundAnnos;

        /** The lower bound annotations. */
        final AnnotationMirrorSet lowerBoundAnnos;

        // indicates that this is an annotation in front of an unbounded wildcard
        // e.g.  < @A ? >
        // For each annotation in this set, if there is no annotation in upperBoundAnnos
        // that is in the same hierarchy then the annotation will be applied to both bounds
        // otherwise the annotation applies to the lower bound only
        final AnnotationMirrorSet possiblyBoth;

        /** Whether or not wildcard has an explicit super bound. */
        final boolean isSuperBounded;

        /** Whether or not wildcard has NO explicit bound whatsoever. */
        final boolean isUnbounded;

        /**
         * Creates a new WildcardBoundAnnos from the given wildcard type, with no upper- or
         * lower-bound annotations.
         *
         * @param wildcard the wildcard type
         */
        WildcardBoundAnnos(AnnotatedWildcardType wildcard) {
            this.wildcard = wildcard;
            this.upperBoundAnnos = new AnnotationMirrorSet();
            this.lowerBoundAnnos = new AnnotationMirrorSet();
            this.possiblyBoth = new AnnotationMirrorSet();

            this.isSuperBounded = AnnotatedTypes.hasExplicitSuperBound(wildcard);
            this.isUnbounded = AnnotatedTypes.hasNoExplicitBound(wildcard);
        }

        void addAnnotation(TypeCompound anno) {
            // if the typepath entry ends in Wildcard then the annotation should go on a bound
            // otherwise, the annotation is in front of the wildcard
            // e.g. @HERE ? extends Object
            boolean isInFrontOfWildcard =
                    anno.getPosition().location.last() != TypePathEntry.WILDCARD;
            if (isInFrontOfWildcard && isUnbounded) {
                possiblyBoth.add(anno);
            } else {
                // A TypePathEntry of WILDCARD indicates that it is placed on the bound
                // use the type of the wildcard bound to determine which set to put it in

                if (isInFrontOfWildcard) {
                    if (isSuperBounded) {
                        upperBoundAnnos.add(anno);
                    } else {
                        lowerBoundAnnos.add(anno);
                    }
                } else { // it's on the bound
                    if (isSuperBounded) {
                        lowerBoundAnnos.add(anno);
                    } else {
                        upperBoundAnnos.add(anno);
                    }
                }
            }
        }

        /**
         * Apply the annotations to wildcard according to the rules outlined in the comment at the
         * beginning of this class.
         */
        void apply(List<AnnotatedTypeVariable[]> distinctUses) {
            AnnotatedTypeMirror extendsBound = wildcard.getExtendsBound();
            AnnotatedTypeMirror superBound = wildcard.getSuperBound();
            // An annotation on a bound that is a reference to a type variable applies to that
            // reference only; see replaceByDistinctUse.
            if (!upperBoundAnnos.isEmpty()
                    && extendsBound.getKind() == TypeKind.TYPEVAR
                    && extendsBound.getAnnotations().isEmpty()) {
                extendsBound =
                        replaceByDistinctUse(
                                wildcard, null, (AnnotatedTypeVariable) extendsBound, distinctUses);
            }
            if (!lowerBoundAnnos.isEmpty()
                    && superBound.getKind() == TypeKind.TYPEVAR
                    && superBound.getAnnotations().isEmpty()) {
                superBound =
                        replaceByDistinctUse(
                                wildcard, null, (AnnotatedTypeVariable) superBound, distinctUses);
            }

            for (AnnotationMirror extAnno : upperBoundAnnos) {
                extendsBound.addAnnotation(extAnno);
            }
            for (AnnotationMirror supAnno : lowerBoundAnnos) {
                superBound.addAnnotation(supAnno);
            }

            for (AnnotationMirror anno : possiblyBoth) {
                superBound.addAnnotation(anno);

                // This will be false if we've defaulted the bounds and are reading them again.
                // In that case, we will have already created an annotation for the extends bound
                // that should be honored and NOT overwritten.
                extendsBound.addMissingAnnotation(anno);
            }
        }
    }

    /**
     * TypeCompounds are implementations of AnnotationMirror that are stored on Elements. Each type
     * compound has a TypeAnnotationPosition which identifies, relative to the "root" of a type,
     * where an annotation should be placed. This method adds all of the given TypeCompounds to the
     * correct location on type by interpreting the TypeAnnotationPosition.
     *
     * <p>Note: We handle all of the Element annotations on a type at once because we need to
     * identify whether or not the element annotation in front of an unbound wildcard (e.g. {@code
     * <@HERE ?>}) should apply to only the super bound or both the super bound and the extends
     * bound.
     *
     * <p>Every annotated reference to a type variable that is a component of {@code type}, not only
     * a reference within the bound of that type variable, is replaced by a distinct use (see {@link
     * #replaceByDistinctUse}): whether a reference is shared with other references is not known
     * here.
     *
     * @see org.checkerframework.framework.util.element.ElementAnnotationUtil.WildcardBoundAnnos
     * @param type the type in which annos should be placed
     * @param annos all of the element annotations, TypeCompounds, for type
     */
    static void annotateViaTypeAnnoPosition(
            AnnotatedTypeMirror type, Collection<TypeCompound> annos)
            throws UnexpectedAnnotationLocationException {
        // This holds one entry per annotated wildcard in the type, typically 0 to 2. Pre-size to
        // 4 (an Object[16] table that holds 5 entries before its first resize) rather than the
        // default Object[64].
        IdentityHashMap<AnnotatedWildcardType, WildcardBoundAnnos> wildcardToAnnos =
                new IdentityHashMap<>(4);
        // The distinct uses of type variables that this method created, each with the reference
        // that it replaced.
        List<AnnotatedTypeVariable[]> distinctUses = new ArrayList<>(2);
        for (TypeCompound anno : annos) {
            List<TypePathEntry> location = anno.position.location;
            AnnotatedTypeMirror target = getTypeAtLocation(type, location, anno, false);
            if (target.getKind() == TypeKind.WILDCARD) {
                addWildcardToBoundMap((AnnotatedWildcardType) target, anno, wildcardToAnnos);
            } else {
                if (target.getKind() == TypeKind.TYPEVAR
                        && !location.isEmpty()
                        && target.getAnnotations().isEmpty()) {
                    AnnotatedTypeMirror parent =
                            getTypeAtLocation(type, location.subList(0, location.size() - 1));
                    target =
                            replaceByDistinctUse(
                                    parent,
                                    location.get(location.size() - 1),
                                    (AnnotatedTypeVariable) target,
                                    distinctUses);
                }
                target.addAnnotation(anno);
            }
        }

        for (WildcardBoundAnnos wildcardAnnos : wildcardToAnnos.values()) {
            wildcardAnnos.apply(distinctUses);
        }

        // Only now give each distinct use its bounds, so that they contain the other distinct
        // uses.
        for (AnnotatedTypeVariable[] useAndReference : distinctUses) {
            AnnotatedTypeVariable use = useAndReference[0];
            AnnotatedTypeVariable reference = useAndReference[1];
            if (reference.getLowerBoundField() != null) {
                use.setLowerBound(new QualifiedCopier().visit(reference.getLowerBoundField()));
            }
            if (reference.getUpperBoundField() != null) {
                use.setUpperBound(new QualifiedCopier().visit(reference.getUpperBoundField()));
            }
        }
    }

    /**
     * Replaces the type variable {@code reference}, which is a component of {@code parent}, by a
     * distinct use of the same type variable and returns that use. An annotation written on a
     * reference to a type variable applies to that reference only, but the reference can be the
     * same object as other references to the type variable. In particular, a reference to a type
     * variable within its own bounds is the type variable itself, as in {@code T extends
     * Comparable<@Nullable T>}.
     *
     * <p>The bounds of the use are set by {@link #annotateViaTypeAnnoPosition} once all annotations
     * are applied: they are shallow copies of the bounds of {@code reference}, so the type stays
     * finite and the annotations of the use do not change the bounds of {@code reference}.
     *
     * @param parent a type with the component {@code reference}
     * @param entry the last entry of the type path from {@code parent} to {@code reference}, or
     *     null if {@code parent} is a wildcard
     * @param reference a reference to a type variable without primary annotations
     * @param distinctUses the uses created so far with the references they replaced; side-effected
     *     by this method
     * @return the distinct use that replaced {@code reference}, or {@code reference} if {@code
     *     parent} is not a type whose component can be replaced
     */
    @SuppressWarnings("interning:not.interned") // looking for the reference itself
    private static AnnotatedTypeVariable replaceByDistinctUse(
            AnnotatedTypeMirror parent,
            @Nullable TypePathEntry entry,
            AnnotatedTypeVariable reference,
            List<AnnotatedTypeVariable[]> distinctUses) {
        // The checks below find the position of reference in parent, which getTypeAtLocation
        // took it from, so they fail only if the type path does not describe parent.
        AnnotatedTypeVariable use;
        switch (parent.getKind()) {
            case DECLARED:
                AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) parent;
                // The same reference can be several type arguments, as in
                // T extends Pair<T, @Nullable T>, so take the index from the type path.
                if (entry == null || entry.tag != TypePathEntryKind.TYPE_ARGUMENT) {
                    return reference;
                }
                int index = entry.arg;
                List<? extends AnnotatedTypeMirror> oldTypeArgs = declaredType.getTypeArguments();
                if (index >= oldTypeArgs.size() || oldTypeArgs.get(index) != reference) {
                    return reference;
                }
                use = distinctUse(reference);
                List<AnnotatedTypeMirror> typeArgs = new ArrayList<>(oldTypeArgs);
                typeArgs.set(index, use);
                declaredType.setTypeArguments(typeArgs);
                break;
            case WILDCARD:
                AnnotatedWildcardType wildcard = (AnnotatedWildcardType) parent;
                if (wildcard.getSuperBound() == reference) {
                    use = distinctUse(reference);
                    wildcard.setSuperBound(use);
                } else if (wildcard.getExtendsBound() == reference) {
                    use = distinctUse(reference);
                    wildcard.setExtendsBound(use);
                } else {
                    return reference;
                }
                break;
            case ARRAY:
                AnnotatedArrayType arrayType = (AnnotatedArrayType) parent;
                if (arrayType.getComponentType() != reference) {
                    return reference;
                }
                use = distinctUse(reference);
                arrayType.setComponentType(use);
                break;
            default:
                return reference;
        }
        distinctUses.add(new AnnotatedTypeVariable[] {use, reference});
        return use;
    }

    /**
     * Returns a type variable with the underlying type of {@code reference} and no annotations,
     * whose bounds {@link #annotateViaTypeAnnoPosition} replaces once all annotations are applied.
     *
     * @param reference a reference to a type variable
     * @return a distinct use of the type variable of {@code reference}
     */
    private static AnnotatedTypeVariable distinctUse(AnnotatedTypeVariable reference) {
        // There is no type factory here to create the type, so copy the reference without its
        // annotations.
        return reference.deepCopy(false);
    }

    /**
     * Creates an entry in wildcardToAnnos for wildcard if one does not already exists. Adds anno to
     * the WildcardBoundAnnos object for wildcard.
     */
    private static void addWildcardToBoundMap(
            AnnotatedWildcardType wildcard,
            TypeCompound anno,
            Map<AnnotatedWildcardType, WildcardBoundAnnos> wildcardToAnnos) {
        WildcardBoundAnnos boundAnnos =
                wildcardToAnnos.computeIfAbsent(wildcard, WildcardBoundAnnos::new);
        boundAnnos.addAnnotation(anno);
    }

    /**
     * Returns true if the typeCompound is a primary annotation for the type it targets (or lower
     * bound if this is a type variable or wildcard ). If you think of a type as a tree-like
     * structure then a nested type any type that is not the root. E.g. {@code @T List< @N
     * String>}, @T is on a top-level NON-nested type where as the annotation @N is on a nested
     * type.
     *
     * @param typeCompound the type compound to inspect
     * @return true if typeCompound is placed on a nested type, false otherwise
     */
    static boolean isOnComponentType(Attribute.TypeCompound typeCompound) {
        return !typeCompound.position.location.isEmpty();
    }

    /**
     * See the Type Annotation Specification on bounds
     * (https://checkerframework.org/jsr308/specification/java-annotation-design.html).
     *
     * <p>TypeAnnotationPositions have bound indices when they represent an upper bound on a
     * TypeVariable. The index 0 ALWAYS refers to the superclass type. If that supertype is implied
     * to be Object (because we didn't specify an extends) then the actual types will be offset by 1
     * (because index 0 is ALWAYS a class.
     *
     * <p>Therefore, These indices will be offset by -1 if the first type in the bound is an
     * interface which implies the specified type itself is an interface.
     *
     * <p>Reminder: There will only be multiple bound types if the upperBound is an intersection.
     *
     * @param upperBoundTypes the list of upperBounds for the type with bound positions you wish to
     *     offset
     * @return the bound offset for all TypeAnnotationPositions of TypeCompounds targeting these
     *     bounds
     */
    static int getBoundIndexOffset(List<? extends AnnotatedTypeMirror> upperBoundTypes) {
        final int boundIndexOffset;
        if (((Type) upperBoundTypes.get(0).getUnderlyingType()).isInterface()) {
            boundIndexOffset = -1;
        } else {
            boundIndexOffset = 0;
        }

        return boundIndexOffset;
    }

    /**
     * Overload of {@link #getTypeAtLocation(AnnotatedTypeMirror, List, TypeCompound, boolean)} with
     * default values {@code null} and {@code false} for the annotation and array component flag, to
     * make usage easier.
     *
     * @param type a type containing the type specified by location
     * @param location a type path into type
     * @return the type specified by location
     * @throws UnexpectedAnnotationLocationException if an unexpected location is found
     */
    static AnnotatedTypeMirror getTypeAtLocation(
            AnnotatedTypeMirror type, List<TypeAnnotationPosition.TypePathEntry> location)
            throws UnexpectedAnnotationLocationException {
        return getTypeAtLocation(type, location, null, false);
    }

    /**
     * Given a TypePath into a type, return the component type that is located at the end of the
     * TypePath.
     *
     * @param type a type containing the type specified by location
     * @param location a type path into type
     * @param anno an annotation to be applied to the inner types of a declared type if the declared
     *     type is itself a component type of an array
     * @param isComponentTypeOfArray true if the type under analysis is a component type of some
     *     array type
     * @return the type specified by location
     * @throws UnexpectedAnnotationLocationException if an unexpected location is found
     */
    private static AnnotatedTypeMirror getTypeAtLocation(
            AnnotatedTypeMirror type,
            List<TypeAnnotationPosition.TypePathEntry> location,
            @Nullable TypeCompound anno,
            boolean isComponentTypeOfArray)
            throws UnexpectedAnnotationLocationException {
        if (location.isEmpty() && type.getKind() != TypeKind.DECLARED) {
            // An annotation with an empty type path on a declared type applies to the outermost
            // enclosing type. This logic is handled together with non-empty type paths in
            // getLocationTypeADT.
            // For other kinds of types, no work is required for an empty type path.
            return type;
        }
        switch (type.getKind()) {
            case NULL:
                return getLocationTypeANT((AnnotatedNullType) type, location);
            case DECLARED:
                return getLocationTypeADT(
                        (AnnotatedDeclaredType) type, location, anno, isComponentTypeOfArray);
            case WILDCARD:
                return getLocationTypeAWT((AnnotatedWildcardType) type, location);
            case ARRAY:
                return getLocationTypeAAT((AnnotatedArrayType) type, location, anno);
            case UNION:
                return getLocationTypeAUT((AnnotatedUnionType) type, location);
            case INTERSECTION:
                return getLocationTypeAIT((AnnotatedIntersectionType) type, location);
            default:
                // Raise an error for all other types below.
        }
        throw new UnexpectedAnnotationLocationException(
                "ElementAnnotationUtil.getTypeAtLocation: "
                        + "unexpected annotation with location found for type: %s (kind: %s) location: ",
                type, type.getKind(), location);
    }

    /**
     * Given a TypePath into a declared type, return the component type that is located at the end
     * of the TypePath.
     *
     * @param type a type containing the type specified by location
     * @param location a type path into type
     * @param anno an annotation to be applied to the inner types of the declared type if the
     *     declared type is itself a component type of an array
     * @param isComponentTypeOfArray true if the type under analysis is a component type of some
     *     array type
     * @return the type specified by location
     * @throws UnexpectedAnnotationLocationException if an unexpected location is found
     */
    private static AnnotatedTypeMirror getLocationTypeADT(
            AnnotatedDeclaredType type,
            List<TypeAnnotationPosition.TypePathEntry> location,
            TypeCompound anno,
            boolean isComponentTypeOfArray)
            throws UnexpectedAnnotationLocationException {
        // List order by outermost type to innermost type.
        ArrayDeque<AnnotatedDeclaredType> outerToInner = new ArrayDeque<>();
        AnnotatedDeclaredType enclosing = type;
        while (enclosing != null) {
            outerToInner.addFirst(enclosing);
            enclosing = enclosing.getEnclosingType();
        }

        // If the AnnotatedDeclaredType is a component of an array type, then apply anno to all
        // possible inner types.
        // NOTE: This workaround can be removed once
        // https://bugs.openjdk.org/browse/JDK-8208470 is fixed
        // The number of enclosing types is outerToInner.size() - 1; there only is
        // work to do if outerToInner contains more than one element.
        if (anno != null
                && isComponentTypeOfArray
                && location.isEmpty()
                && outerToInner.size() > 1) {
            ArrayDeque<AnnotatedDeclaredType> innerTypes = new ArrayDeque<>(outerToInner);
            innerTypes.removeFirst();
            while (!innerTypes.isEmpty()) {
                innerTypes.removeFirst().addAnnotation(anno);
            }
        }

        // Walk `location` with an index instead of copying it into an ArrayList and repeatedly
        // calling remove(0).
        boolean error = false;
        int idx = 0;
        int locSize = location.size();
        while (idx < locSize) {
            TypePathEntry currentLocation = location.get(idx++);
            switch (currentLocation.tag) {
                case INNER_TYPE:
                    outerToInner.removeFirst();
                    break;
                case TYPE_ARGUMENT:
                    AnnotatedDeclaredType innerType = outerToInner.getFirst();
                    if (currentLocation.arg < innerType.getTypeArguments().size()) {
                        AnnotatedTypeMirror typeArg =
                                innerType.getTypeArguments().get(currentLocation.arg);
                        return getTypeAtLocation(typeArg, location.subList(idx, locSize));
                    } else {
                        error = true;
                        break;
                    }
                default:
                    error = true;
            }
            if (error) {
                break;
            }
        }

        if (outerToInner.isEmpty() || error) {
            throw new UnexpectedAnnotationLocationException(
                    "ElementAnnotationUtil.getLocationTypeADT: invalid location %s for type: %s",
                    location, type);
        }

        return outerToInner.getFirst();
    }

    private static AnnotatedTypeMirror getLocationTypeANT(
            AnnotatedNullType type, List<TypeAnnotationPosition.TypePathEntry> location)
            throws UnexpectedAnnotationLocationException {
        if (location.size() == 1 && location.get(0).tag == TypePathEntryKind.TYPE_ARGUMENT) {
            return type;
        }

        throw new UnexpectedAnnotationLocationException(
                "ElementAnnotationUtil.getLocationTypeANT: " + "invalid location %s for type: %s ",
                location, type);
    }

    private static AnnotatedTypeMirror getLocationTypeAWT(
            final AnnotatedWildcardType type, List<TypeAnnotationPosition.TypePathEntry> location)
            throws UnexpectedAnnotationLocationException {

        // the last step into the Wildcard type is handled in WildcardToBoundAnnos.addAnnotation
        if (location.size() == 1) {
            return type;
        }

        if (!location.isEmpty()
                && location.get(0).tag == TypeAnnotationPosition.TypePathEntryKind.WILDCARD) {
            if (AnnotatedTypes.hasExplicitExtendsBound(type)) {
                return getTypeAtLocation(type.getExtendsBound(), tail(location));
            } else if (AnnotatedTypes.hasExplicitSuperBound(type)) {
                return getTypeAtLocation(type.getSuperBound(), tail(location));
            } else {
                return getTypeAtLocation(type.getExtendsBound(), tail(location));
            }
        } else {
            throw new UnexpectedAnnotationLocationException(
                    "ElementAnnotationUtil.getLocationTypeAWT: "
                            + "invalid location %s for type: %s ",
                    location, type);
        }
    }

    /**
     * When we have an (e.g. @Odd int @NonNull []) the type-annotation position of the array
     * annotation (@NonNull) is really the outermost type in the TypeAnnotationPosition and it will
     * NOT have TypePathEntryKind.ARRAY at the end of its position. The position of the component
     * type (@Odd) is considered deeper in the type and therefore has the TypePathEntryKind.ARRAY in
     * its position.
     */
    private static AnnotatedTypeMirror getLocationTypeAAT(
            AnnotatedArrayType type,
            List<TypeAnnotationPosition.TypePathEntry> location,
            TypeCompound anno)
            throws UnexpectedAnnotationLocationException {
        if (!location.isEmpty()
                && location.get(0).tag == TypeAnnotationPosition.TypePathEntryKind.ARRAY) {
            AnnotatedTypeMirror comptype = type.getComponentType();
            return getTypeAtLocation(comptype, tail(location), anno, true);
        } else {
            throw new UnexpectedAnnotationLocationException(
                    "ElementAnnotationUtil.annotateAAT: " + "invalid location %s for type: %s ",
                    location, type);
        }
    }

    /*
     * TODO: this case should never occur!
     * A union type can only occur in special locations, e.g. for exception
     * parameters. The EXCEPTION_PARAMETER TartetType should be used to
     * decide which of the alternatives in the union to annotate.
     * Only the TypePathEntry is not enough.
     * As a hack, always annotate the first alternative.
     */
    private static AnnotatedTypeMirror getLocationTypeAUT(
            AnnotatedUnionType type, List<TypeAnnotationPosition.TypePathEntry> location)
            throws UnexpectedAnnotationLocationException {
        AnnotatedTypeMirror comptype = type.getAlternatives().get(0);
        return getTypeAtLocation(comptype, location);
    }

    /** Intersection types use the TYPE_ARGUMENT index to separate the individual types. */
    private static AnnotatedTypeMirror getLocationTypeAIT(
            AnnotatedIntersectionType type, List<TypeAnnotationPosition.TypePathEntry> location)
            throws UnexpectedAnnotationLocationException {
        if (!location.isEmpty()
                && location.get(0).tag == TypeAnnotationPosition.TypePathEntryKind.TYPE_ARGUMENT) {
            AnnotatedTypeMirror bound = type.getBounds().get(location.get(0).arg);
            return getTypeAtLocation(bound, tail(location));
        } else {
            throw new UnexpectedAnnotationLocationException(
                    "ElementAnnotationUtil.getLocatonTypeAIT: invalid location %s for type: %s ",
                    location, type);
        }
    }

    private static <T> List<T> tail(List<T> list) {
        return list.subList(1, list.size());
    }

    /** Exception indicating an invalid location for an annotation was found. */
    @SuppressWarnings("serial")
    public static class UnexpectedAnnotationLocationException extends Exception {

        /**
         * Creates an UnexpectedAnnotationLocationException.
         *
         * @param format format string
         * @param args arguments to the format string
         */
        @FormatMethod
        private UnexpectedAnnotationLocationException(String format, Object... args) {
            super(String.format(format, args));
        }
    }
}
