package org.checkerframework.checker.nullness;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.VariableTree;

import org.checkerframework.checker.nullness.KeyForPropagator.PropagationDirection;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.treeannotator.TreeAnnotator;
import org.checkerframework.framework.util.TypeArgumentMapper;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.List;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;

/**
 * For the following initializations we wish to propagate the annotations from the left-hand side to
 * the right-hand side or vice versa:
 *
 * <p>1. If a keySet is being saved to a newly declared set, we transfer the annotations from the
 * keySet to the lhs. e.g.,
 *
 * <pre>{@code
 * // The user is not required to explicitly annotate the LHS's type argument with @KeyFor("m")
 * Set<String> keySet = m.keySet();
 * }</pre>
 *
 * 2. If a variable declaration contains type arguments with an @KeyFor annotation and its
 * initializer is a new class tree with corresponding type arguments that have an @UknownKeyFor
 * primary annotation, we transfer from the LHS to RHS. e.g.,
 *
 * <pre>{@code
 * // The user does not have to write @KeyFor("m") on both sides
 * List<@KeyFor("m") String> keys = new ArrayList<String>();
 * }</pre>
 *
 * 3. IMPORTANT NOTE: The following case must be (and is) handled in KeyForAnnotatedTypeFactory. In
 * BaseTypeVisitor we check to make sure that the constructor called in a NewClassTree is actually
 * compatible with the annotations placed on the NewClassTree. This requires that, prior to this
 * check we also propagate the annotations to this constructor in constructorFromUse so that the
 * constructor call matches the type given to the NewClassTree.
 *
 * <p>Note propagation only occurs between two AnnotatedDeclaredTypes. If either side is not an
 * AnnotatedDeclaredType then this class does nothing.
 *
 * @see
 *     org.checkerframework.checker.nullness.KeyForAnnotatedTypeFactory#constructorFromUse(com.sun.source.tree.NewClassTree)
 */
public class KeyForPropagationTreeAnnotator extends TreeAnnotator {
    /** The propagator that copies {@code @KeyFor} annotations between type arguments. */
    private final KeyForPropagator keyForPropagator;

    /** The {@code java.util.Map#keySet()} method. */
    private final ExecutableElement keySetMethod;

    /** The {@code java.util.Map} element. */
    private final TypeElement mapElement;

    /** The {@code java.util.Set} element. */
    private final TypeElement setElement;

    /**
     * Creates a KeyForPropagationTreeAnnotator.
     *
     * @param atypeFactory the type factory
     * @param propagationTreeAnnotator the propagator that copies {@code @KeyFor} annotations
     */
    public KeyForPropagationTreeAnnotator(
            AnnotatedTypeFactory atypeFactory, KeyForPropagator propagationTreeAnnotator) {
        super(atypeFactory);
        this.keyForPropagator = propagationTreeAnnotator;
        keySetMethod =
                TreeUtils.getMethod("java.util.Map", "keySet", 0, atypeFactory.getProcessingEnv());
        mapElement = (TypeElement) keySetMethod.getEnclosingElement();
        setElement = TypesUtils.getTypeElement(keySetMethod.getReturnType());
    }

    /**
     * Returns true iff expression is a call to java.util.Map.KeySet.
     *
     * @return true iff expression is a call to java.util.Map.KeySet
     */
    public boolean isCallToKeyset(ExpressionTree expression) {
        return TreeUtils.isMethodInvocation(
                expression, keySetMethod, atypeFactory.getProcessingEnv());
    }

    /**
     * Transfers annotations on type arguments from the initializer to the variableTree, if the
     * initializer is a call to java.util.Map.keySet.
     */
    @Override
    public Void visitVariable(VariableTree variableTree, AnnotatedTypeMirror type) {
        super.visitVariable(variableTree, type);

        // This should only happen on Map.keySet();
        if (type.getKind() == TypeKind.DECLARED) {
            ExpressionTree initializer = variableTree.getInitializer();

            if (isCallToKeyset(initializer)) {
                AnnotatedDeclaredType variableType = (AnnotatedDeclaredType) type;
                AnnotatedTypeMirror initializerType = atypeFactory.getAnnotatedType(initializer);

                // Propagate just for declared (class) types, not for array types, boxed primitives,
                // etc.
                if (variableType.getKind() == TypeKind.DECLARED) {
                    keyForPropagator.propagate(
                            (AnnotatedDeclaredType) initializerType,
                            variableType,
                            PropagationDirection.TO_SUPERTYPE,
                            atypeFactory);
                }
            }
        }

        return null;
    }

    /** Transfers annotations to type if the left-hand side is a variable declaration. */
    @Override
    public Void visitNewClass(NewClassTree tree, AnnotatedTypeMirror type) {
        keyForPropagator.propagateNewClassTree(
                tree, type, (KeyForAnnotatedTypeFactory) atypeFactory);
        return super.visitNewClass(tree, type);
    }

    /**
     * When visiting {@code Map.keySet()} calls, merge the map key's {@code @KeyFor} into the
     * returned Set element.
     *
     * <p>{@inheritDoc}
     */
    @Override
    public Void visitMethodInvocation(MethodInvocationTree tree, AnnotatedTypeMirror type) {
        if (isCallToKeyset(tree) && type.getKind() == TypeKind.DECLARED) {
            AnnotatedTypeMirror receiverType = atypeFactory.getReceiverType(tree);
            if (receiverType != null) {
                AnnotatedTypeMirror mapKeyType = firstTypeArgumentAs(receiverType, mapElement);
                AnnotatedTypeMirror setElementType = firstTypeArgumentAs(type, setElement);
                if (mapKeyType != null && setElementType != null) {
                    mergeKeyFor(mapKeyType, setElementType);
                }
            }
        }
        return super.visitMethodInvocation(tree, type);
    }

    /**
     * Returns the type argument of {@code type} that {@code type} passes as the first type argument
     * of its supertype {@code superElement}: for {@code StrMap<@A Integer, @B String>} and {@code
     * Map}, where {@code class StrMap<V, K> extends HashMap<K, V>}, this is {@code @B String}. For
     * a type variable, a wildcard, or an intersection type, this uses its upper bounds.
     *
     * <p>This does not use {@code AnnotatedTypes.asSuper}, which also returns a type argument that
     * is written in the {@code extends} clause of a class. An expression in its {@code @KeyFor}
     * annotation, such as {@code this.f}, is not viewpoint-adapted to the use of the class.
     *
     * @param type a type
     * @param superElement a generic class or interface
     * @return the type argument, which is part of {@code type}, or null if there is none
     */
    private @Nullable AnnotatedTypeMirror firstTypeArgumentAs(
            AnnotatedTypeMirror type, TypeElement superElement) {
        switch (type.getKind()) {
            case TYPEVAR:
                return firstTypeArgumentAs(
                        ((AnnotatedTypeVariable) type).getUpperBound(), superElement);
            case WILDCARD:
                return firstTypeArgumentAs(
                        ((AnnotatedWildcardType) type).getExtendsBound(), superElement);
            case INTERSECTION:
                for (AnnotatedTypeMirror bound : ((AnnotatedIntersectionType) type).getBounds()) {
                    AnnotatedTypeMirror result = firstTypeArgumentAs(bound, superElement);
                    if (result != null) {
                        return result;
                    }
                }
                return null;
            case DECLARED:
                AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) type;
                List<AnnotatedTypeMirror> typeArgs = declaredType.getTypeArguments();
                if (typeArgs.isEmpty()) {
                    return null;
                }
                TypeElement typeElement =
                        (TypeElement) declaredType.getUnderlyingType().asElement();
                for (Pair<Integer, Integer> indices :
                        TypeArgumentMapper.mapTypeArgumentIndices(
                                typeElement, superElement, atypeFactory.types)) {
                    if (indices.second == 0) {
                        return typeArgs.get(indices.first);
                    }
                }
                return null;
            default:
                return null;
        }
    }

    /**
     * Merges the {@code @KeyFor} annotation of the key type of the receiver of {@code keySet()}
     * into the element type of the result, which then is a key for the maps of both annotations.
     *
     * @param mapKeyType the key type of the receiver
     * @param setElementType the element type of the result; is side-effected by this method
     */
    private void mergeKeyFor(AnnotatedTypeMirror mapKeyType, AnnotatedTypeMirror setElementType) {
        AnnotationMirror mapKeyFor = mapKeyType.getEffectiveAnnotation(KeyFor.class);
        if (mapKeyFor == null) {
            return;
        }
        AnnotationMirror elementKeyFor = setElementType.getEffectiveAnnotation(KeyFor.class);
        AnnotationMirror merged =
                elementKeyFor == null
                        ? mapKeyFor
                        : atypeFactory
                                .getQualifierHierarchy()
                                .greatestLowerBoundQualifiers(mapKeyFor, elementKeyFor);
        if (merged != null) {
            setElementType.replaceAnnotation(merged);
        }
    }
}
