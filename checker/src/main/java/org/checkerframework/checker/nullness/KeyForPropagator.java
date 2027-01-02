package org.checkerframework.checker.nullness;

import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.nullness.qual.UnknownKeyFor;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeReplacer;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.util.Types;

/**
 * KeyForPropagator is used to move nested KeyFor annotations in type arguments from one side of a
 * pseudo-assignment to the other. The KeyForPropagationTreeAnnotator details the locations in which
 * this occurs.
 *
 * @see org.checkerframework.checker.nullness.KeyForPropagationTreeAnnotator
 */
public class KeyForPropagator {
    public enum PropagationDirection {
        // transfer FROM the super type to the subtype
        TO_SUBTYPE,

        // transfer FROM the subtype to the supertype
        TO_SUPERTYPE,

        // first execute TO_SUBTYPE then TO_SUPERTYPE, if TO_SUBTYPE actually transfers
        // an annotation for a particular type T then T will not be affected by the
        // TO_SUPERTYPE transfer because it will already have a KeyFor annotation
        BOTH
    }

    /**
     * The top type of the KeyFor hierarchy.
     *
     * <p>This class will replace @UnknownKeyFor annotations. It will also add annotations when they
     * are missing for types that require primary annotation (i.e. not TypeVars, Wildcards,
     * Intersections, or Unions).
     */
    private final AnnotationMirror UNKNOWN_KEYFOR;

    /** Instance of {@link KeyForPropagationReplacer}. */
    private final KeyForPropagationReplacer replacer = new KeyForPropagationReplacer();

    /**
     * Creates a KeyForPropagator.
     *
     * @param unknownKeyfor an {@link UnknownKeyFor} annotation
     */
    public KeyForPropagator(AnnotationMirror unknownKeyfor) {
        this.UNKNOWN_KEYFOR = unknownKeyfor;
    }

    /**
     * Propagate annotations from the type arguments of one type to another. Which type is the
     * source and destination of the annotations depends on the direction parameter. Only @KeyFor
     * annotations are propagated and only if the type to which it would be propagated contains
     * an @UnknownKeyFor or contains no key for annotations of any kind. If any of the type
     * arguments are wildcards than they are ignored. Annotations are propagated only between type
     * arguments that correspond as described at {@link #forwardedTypeParameters}.
     *
     * <p>Note the primary annotations of subtype/supertype are not used.
     *
     * <p>Simple Example:
     *
     * <pre>{@code
     * typeOf(subtype) = ArrayList<@KeyFor("a") String>
     * typeOf(supertype) = List<@UnknownKeyFor String>
     * direction = TO_SUPERTYPE
     * }</pre>
     *
     * The type of supertype after propagate would be: {@code List<@KeyFor("a") String>}
     *
     * <p>A more complex example would be:
     *
     * <pre>{@code
     * typeOf(subtype) = HashMap<@UnknownKeyFor String, @KeyFor("b") List<@KeyFor("c") String>>
     * typeOf(supertype) = Map<@KeyFor("a") String, @KeyFor("b") List<@KeyFor("c") String>>
     * direction = TO_SUBTYPE
     * }</pre>
     *
     * The type of subtype after propagate would be: {@code HashMap<@KeyFor("a")
     * String, @KeyFor("b") List<@KeyFor("c") String>>}
     */
    public void propagate(
            AnnotatedDeclaredType subtype,
            AnnotatedDeclaredType supertype,
            PropagationDirection direction,
            AnnotatedTypeFactory typeFactory) {
        TypeElement subtypeElement = (TypeElement) subtype.getUnderlyingType().asElement();
        TypeElement supertypeElement = (TypeElement) supertype.getUnderlyingType().asElement();

        // Note: The right-hand side of this or expression will cover raw types
        if (subtype.getTypeArguments().isEmpty()) {
            return;
        } // else

        // this can happen for two reasons:
        //  1) the subclass introduced NEW type arguments when the superclass had none
        //  2) the supertype was RAW.
        // In either case, there is no reason to propagate
        if (supertype.getTypeArguments().isEmpty()) {
            return;
        }

        int[] forwarded = forwardedTypeParameters(subtypeElement, supertypeElement, typeFactory);

        List<AnnotatedTypeMirror> subtypeArgs = subtype.getTypeArguments();
        List<AnnotatedTypeMirror> supertypeArgs = supertype.getTypeArguments();

        for (int i = 0; i < forwarded.length; i++) {
            if (forwarded[i] == -1) {
                continue;
            }
            AnnotatedTypeMirror subtypeArg = subtypeArgs.get(forwarded[i]);
            AnnotatedTypeMirror supertypeArg = supertypeArgs.get(i);

            if (subtypeArg.getKind() == TypeKind.WILDCARD
                    || supertypeArg.getKind() == TypeKind.WILDCARD) {
                continue;
            }

            switch (direction) {
                case TO_SUBTYPE:
                    replacer.visit(supertypeArg, subtypeArg);
                    break;

                case TO_SUPERTYPE:
                    replacer.visit(subtypeArg, supertypeArg);
                    break;

                case BOTH:
                    // note if they both have an annotation nothing will happen
                    replacer.visit(subtypeArg, supertypeArg);
                    replacer.visit(supertypeArg, subtypeArg);
                    break;
            }
        }
    }

    /**
     * Returns, for each type parameter of {@code supertype}, the index of the type parameter of
     * {@code subtype} that is passed for it with its {@code @KeyFor} qualifier unchanged, or -1 if
     * there is none.
     *
     * <p>That a type parameter is passed for another one, which {@link
     * org.checkerframework.framework.util.TypeArgumentMapper} computes, does not mean that its
     * qualifier is: for {@code class RealMap<V, K> extends HashMap<@KeyFor("real") K, V>}, the keys
     * of a {@code RealMap<Integer, @KeyFor("other") String>} are keys of {@code real}, and need not
     * be keys of {@code other}. This method returns -1 for the key type in this case.
     *
     * <p>If {@code subtype} inherits {@code supertype} along several paths, a type parameter must
     * be passed unchanged along all of them. Java requires that the paths agree on the Java types
     * of the type arguments, but not on their qualifiers: a {@code class C<V, K> extends HashMap<K,
     * V> implements RealInterface<K, V>}, where {@code interface RealInterface<K, V> extends
     * Map<@KeyFor("real") K, V>}, can be modified through the type {@code RealInterface}, so its
     * keys need not have the qualifier of {@code K}.
     *
     * @param subtype a class or interface
     * @param supertype a class or interface
     * @param typeFactory the type factory
     * @return for each type parameter of {@code supertype}, the index of the type parameter of
     *     {@code subtype} that is passed for it unchanged along all paths, or -1; all are -1 if
     *     {@code subtype} is not a subtype of {@code supertype}
     */
    /*package-private*/ int[] forwardedTypeParameters(
            TypeElement subtype, TypeElement supertype, AnnotatedTypeFactory typeFactory) {
        return forwardedTypeParameters(subtype, supertype, typeFactory, new HashMap<>());
    }

    /**
     * Implements {@link #forwardedTypeParameters(TypeElement, TypeElement, AnnotatedTypeFactory)}.
     *
     * @param subtype a class or interface
     * @param supertype a class or interface
     * @param typeFactory the type factory
     * @param results the results for {@code supertype} and the subtypes of it that have been
     *     visited, so that each is visited once although it can be on many paths; side-effected
     * @return see {@link #forwardedTypeParameters(TypeElement, TypeElement, AnnotatedTypeFactory)};
     *     not to be modified
     */
    private int[] forwardedTypeParameters(
            TypeElement subtype,
            TypeElement supertype,
            AnnotatedTypeFactory typeFactory,
            Map<TypeElement, int[]> results) {
        int[] known = results.get(subtype);
        if (known != null) {
            return known;
        }
        int[] result = new int[supertype.getTypeParameters().size()];
        if (subtype.equals(supertype)) {
            Arrays.setAll(result, i -> i);
            results.put(subtype, result);
            return result;
        }
        Arrays.fill(result, -1);
        Types types = typeFactory.getProcessingEnv().getTypeUtils();
        boolean isFirstPath = true;
        // The type arguments of a type declaration are its type parameters, so those of its direct
        // supertypes show what it passes for them. An annotation in the extends or implements
        // clause is the primary annotation of the type variable.
        for (AnnotatedDeclaredType direct :
                typeFactory.getFrozenAnnotatedType(subtype).directSupertypes()) {
            TypeElement directElement = (TypeElement) direct.getUnderlyingType().asElement();
            if (!TypesUtils.isErasedSubtype(directElement.asType(), supertype.asType(), types)) {
                continue;
            }
            int[] fromDirect =
                    forwardedTypeParameters(directElement, supertype, typeFactory, results);
            List<AnnotatedTypeMirror> directArgs = direct.getTypeArguments();
            for (int i = 0; i < result.length; i++) {
                int index = -1;
                // A raw type has no type arguments.
                if (fromDirect[i] != -1 && fromDirect[i] < directArgs.size()) {
                    index =
                            indexOfUnchangedParameter(
                                    directArgs.get(fromDirect[i]), subtype, types);
                }
                if (isFirstPath) {
                    result[i] = index;
                } else if (result[i] != index) {
                    result[i] = -1;
                }
            }
            isFirstPath = false;
        }
        results.put(subtype, result);
        return result;
    }

    /**
     * Returns the index of the type parameter of {@code typeElement} that {@code typeArg} is a use
     * of, if that use has no {@code @KeyFor} qualifier; otherwise, returns -1.
     *
     * @param typeArg a type argument in an extends or implements clause of {@code typeElement}
     * @param typeElement a class or interface
     * @param types the type utilities
     * @return the index of the type parameter that {@code typeArg} is an unqualified use of, or -1
     */
    private int indexOfUnchangedParameter(
            AnnotatedTypeMirror typeArg, TypeElement typeElement, Types types) {
        if (typeArg.getKind() != TypeKind.TYPEVAR
                || typeArg.getAnnotationInHierarchy(UNKNOWN_KEYFOR) != null) {
            return -1;
        }
        return typeElement
                .getTypeParameters()
                .indexOf(types.asElement(typeArg.getUnderlyingType()));
    }

    /**
     * Propagate annotations from the type arguments of {@code type} to the assignment context of
     * {@code newClassTree} if one exists.
     *
     * @param newClassTree new class tree
     * @param type annotated type of {@code newClassTree}
     * @param atypeFactory factory
     */
    public void propagateNewClassTree(
            NewClassTree newClassTree,
            AnnotatedTypeMirror type,
            KeyForAnnotatedTypeFactory atypeFactory) {
        if (type.getKind() != TypeKind.DECLARED || TreeUtils.isDiamondTree(newClassTree)) {
            return;
        }
        TreePath path = atypeFactory.getPath(newClassTree);
        if (path == null) {
            return;
        }
        Tree assignmentContext = TreePathUtil.getContextForPolyExpression(path);
        AnnotatedTypeMirror assignedTo;
        if (assignmentContext instanceof VariableTree) {
            if (TreeUtils.isVariableTreeDeclaredUsingVar((VariableTree) assignmentContext)) {
                return;
            }
            assignedTo = atypeFactory.getAnnotatedTypeLhs(assignmentContext);
        } else {
            return;
        }

        // array types and boxed primitives etc don't require propagation
        if (assignedTo.getKind() == TypeKind.DECLARED) {
            propagate(
                    (AnnotatedDeclaredType) type,
                    (AnnotatedDeclaredType) assignedTo,
                    PropagationDirection.TO_SUBTYPE,
                    atypeFactory);
        }
    }

    /**
     * An {@link AnnotatedTypeReplacer} that copies the annotation in KeyFor hierarchy from the
     * first types to the second type, if the second type is annotated with @UnknownKeyFor or has no
     * annotation in the KeyFor hierarchy.
     */
    private class KeyForPropagationReplacer extends AnnotatedTypeReplacer {
        @Override
        protected void replaceAnnotations(AnnotatedTypeMirror from, AnnotatedTypeMirror to) {
            AnnotationMirror fromKeyFor = from.getAnnotationInHierarchy(UNKNOWN_KEYFOR);
            if (fromKeyFor != null) {
                if (to.hasAnnotation(UNKNOWN_KEYFOR)
                        || to.getAnnotationInHierarchy(UNKNOWN_KEYFOR) == null) {
                    to.replaceAnnotation(fromKeyFor);
                }
            }
        }
    }
}
