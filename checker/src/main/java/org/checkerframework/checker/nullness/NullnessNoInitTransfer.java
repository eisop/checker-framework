package org.checkerframework.checker.nullness;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.Tree;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.dataflow.analysis.ConditionalTransferResult;
import org.checkerframework.dataflow.analysis.TransferInput;
import org.checkerframework.dataflow.analysis.TransferResult;
import org.checkerframework.dataflow.cfg.node.ArrayAccessNode;
import org.checkerframework.dataflow.cfg.node.FieldAccessNode;
import org.checkerframework.dataflow.cfg.node.InstanceOfNode;
import org.checkerframework.dataflow.cfg.node.MethodAccessNode;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.NullLiteralNode;
import org.checkerframework.dataflow.cfg.node.ThrowNode;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.util.PurityUtils;
import org.checkerframework.framework.flow.CFAbstractStore;
import org.checkerframework.framework.flow.CFAbstractTransfer;
import org.checkerframework.framework.flow.CFValue;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypeSystemError;
import org.checkerframework.javacutil.TypesUtils;

import java.util.List;
import java.util.Map;
import java.util.Queue;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.Elements;

/**
 * Transfer function for the non-null type system. Performs the following refinements:
 *
 * <ol>
 *   <li>After an expression is compared with the {@code null} literal, then that expression can
 *       safely be considered {@link NonNull} if the result of the comparison is false or {@link
 *       Nullable} if the result is true.
 *   <li>If an expression is dereferenced, then it can safely be assumed to non-null in the future.
 *       If it would not be, then the dereference would have raised a {@link NullPointerException}.
 *   <li>Tracks whether the current invocation is known to instantiate {@link PolyNull} as {@link
 *       Nullable}, because a {@link PolyNull} expression was found to be null, and if so gives
 *       {@link Nullable} values the {@link PolyNull} form.
 * </ol>
 */
public class NullnessNoInitTransfer
        extends CFAbstractTransfer<CFValue, NullnessNoInitStore, NullnessNoInitTransfer> {

    /** The @{@link NonNull} annotation. */
    protected final AnnotationMirror NONNULL;

    /** The @{@link Nullable} annotation. */
    protected final AnnotationMirror NULLABLE;

    /** The @{@link PolyNull} annotation. */
    protected final AnnotationMirror POLYNULL;

    /**
     * Java's Map interface.
     *
     * <p>The qualifiers in this type don't matter -- it is not used as a fully-annotated
     * AnnotatedDeclaredType, but just passed to asSuper().
     */
    protected final AnnotatedDeclaredType MAP_TYPE;

    /**
     * Java's Queue interface.
     *
     * <p>The qualifiers in this type don't matter -- it is not used as a fully-annotated
     * AnnotatedDeclaredType, but just passed to asSuper().
     */
    protected final AnnotatedDeclaredType QUEUE_TYPE;

    /** The type factory for the nullness analysis that was passed to the constructor. */
    protected final NullnessNoInitAnnotatedTypeFactory nullnessTypeFactory;

    /**
     * The type factory for the map key analysis, or null if the Map Key Checker should not be run.
     */
    protected final @Nullable KeyForAnnotatedTypeFactory keyForTypeFactory;

    /** True if -AassumeKeyFor was provided on the command line. */
    private final boolean assumeKeyFor;

    /**
     * True if conservativeArgumentNullnessAfterInvocation flag is turned off, meaning that after a
     * method call or constructor invocation, arguments of the invocation (including the receiver)
     * are assumed to be non-null.
     */
    private final boolean nonNullAssumptionAfterInvocation;

    /**
     * Create a new NullnessTransfer for the given analysis.
     *
     * @param analysis nullness analysis
     */
    public NullnessNoInitTransfer(NullnessNoInitAnalysis analysis) {
        super(analysis);
        this.nullnessTypeFactory = (NullnessNoInitAnnotatedTypeFactory) analysis.getTypeFactory();
        Elements elements = nullnessTypeFactory.getElementUtils();
        BaseTypeChecker checker = nullnessTypeFactory.getChecker();
        assumeKeyFor = checker.hasOption("assumeKeyFor");
        if (assumeKeyFor) {
            this.keyForTypeFactory = null;
        } else {
            // It is error-prone to put a type factory in a field.  It is OK here because
            // keyForTypeFactory is used only to call methods isMapGet() and isKeyForMap().
            this.keyForTypeFactory =
                    nullnessTypeFactory.getTypeFactoryOfSubchecker(KeyForSubchecker.class);
        }

        NONNULL = AnnotationBuilder.fromClass(elements, NonNull.class);
        NULLABLE = AnnotationBuilder.fromClass(elements, Nullable.class);
        POLYNULL = AnnotationBuilder.fromClass(elements, PolyNull.class);

        MAP_TYPE =
                (AnnotatedDeclaredType)
                        AnnotatedTypeMirror.createType(
                                TypesUtils.typeFromClass(Map.class, analysis.getTypes(), elements),
                                nullnessTypeFactory,
                                false);

        QUEUE_TYPE =
                (AnnotatedDeclaredType)
                        AnnotatedTypeMirror.createType(
                                TypesUtils.typeFromClass(
                                        Queue.class, analysis.getTypes(), elements),
                                nullnessTypeFactory,
                                false);

        nonNullAssumptionAfterInvocation =
                !analysis.getTypeFactory()
                        .getChecker()
                        .getBooleanOption("conservativeArgumentNullnessAfterInvocation", false);
    }

    /**
     * Sets a given {@link Node} to non-null in the given {@code store}. Calls to this method
     * implement case 2.
     *
     * @param store the store to update
     * @param node the node that should be non-null
     */
    protected void makeNonNull(NullnessNoInitStore store, Node node) {
        JavaExpression internalRepr = JavaExpression.fromNode(node);
        store.insertValue(internalRepr, NONNULL);
    }

    /**
     * Sets a given node to non-null in the given transfer result.
     *
     * @param result the transfer result
     * @param node the node to make non-null
     */
    protected void makeNonNull(TransferResult<CFValue, NullnessNoInitStore> result, Node node) {
        if (result.containsTwoStores()) {
            makeNonNull(result.getThenStore(), node);
            makeNonNull(result.getElseStore(), node);
        } else {
            makeNonNull(result.getRegularStore(), node);
        }
    }

    /**
     * Refine the given result to @NonNull.
     *
     * @param result the result to refine
     */
    protected void refineToNonNull(TransferResult<CFValue, NullnessNoInitStore> result) {
        CFValue oldResultValue = result.getResultValue();
        CFValue refinedResultValue =
                analysis.createSingleAnnotationValue(NONNULL, oldResultValue.getUnderlyingType());
        CFValue newResultValue = refinedResultValue.mostSpecific(oldResultValue, null);
        result.setResultValue(newResultValue);
    }

    /**
     * Refine the given result of an invocation of {@code Map.get}, whose argument is a key for the
     * map, to the map's value type. The key has a value, so the result is null only if that value
     * is:
     *
     * <ul>
     *   <li>If the upper bound of the value type is @NonNull, so is the result.
     *   <li>If the value type has another primary annotation, such as @PolyNull, the result has it
     *       too.
     *   <li>If the value type is a type variable or wildcard without a primary annotation, the
     *       result has none either: its nullness is that of the instantiation. The result is not
     *       refined for a wildcard whose upper bound has a primary annotation.
     * </ul>
     *
     * Except in the first case, this only replaces a @Nullable result, which is what the
     * declaration of {@code Map.get} gives. Any other result, from an override or from flow
     * analysis, is kept.
     *
     * @param result the result to refine
     * @param n the invocation of {@code Map.get}
     * @param mapType the type of the receiver, as a {@code Map}
     */
    private void refineMapGet(
            TransferResult<CFValue, NullnessNoInitStore> result,
            MethodInvocationNode n,
            AnnotatedDeclaredType mapType) {
        AnnotatedTypeMirror valueType = getMapValueType(mapType);
        AnnotationMirror effective = valueType.getEffectiveAnnotationInHierarchy(NONNULL);
        if (effective != null && AnnotationUtils.areSame(effective, NONNULL)) {
            makeNonNull(result, n);
            refineToNonNull(result);
            return;
        }

        CFValue oldValue = result.getResultValue();
        AnnotationMirror valueAnno = valueType.getAnnotationInHierarchy(NONNULL);
        if (oldValue == null
                || !AnnotationUtils.containsSame(oldValue.getAnnotations(), NULLABLE)
                || (valueAnno != null && AnnotationUtils.areSame(valueAnno, NULLABLE))) {
            return;
        }
        if (hasAnnotatedWildcardBound(valueType)) {
            // The Java type of the result does not contain the annotation of the bound, so a result
            // without an annotation would lose it.
            return;
        }
        AnnotationMirrorSet annos = new AnnotationMirrorSet();
        if (valueAnno != null) {
            annos.add(valueAnno);
        } else if (!oldValue.canBeMissingAnnotations()
                || !returnsMapValueType(n.getTarget().getMethod())) {
            // Without an annotation, the result would have the nullness of its own Java type, which
            // must therefore be the value type. It is not for a raw map, or if an override of get
            // returns a subtype of the value type.
            return;
        }
        result.setResultValue(analysis.createAbstractValue(annos, oldValue.getUnderlyingType()));
    }

    /**
     * Returns true if {@code type} is a wildcard, or the capture of one, whose upper bound has a
     * primary nullness annotation, such as {@code ? extends @Nullable CharSequence}, but not {@code
     * ? extends V} for a type variable {@code V}. If the upper bound is itself a wildcard or a
     * captured type variable, uses the upper bound of that one.
     *
     * @param type a type
     * @return true if {@code type} is a wildcard or its capture, and its upper bound is annotated
     */
    private boolean hasAnnotatedWildcardBound(AnnotatedTypeMirror type) {
        boolean isWildcard = false;
        AnnotatedTypeMirror upperBound = type;
        while (true) {
            if (upperBound.getKind() == TypeKind.WILDCARD) {
                upperBound = ((AnnotatedWildcardType) upperBound).getExtendsBound();
            } else if (TypesUtils.isCapturedTypeVariable(upperBound.getUnderlyingType())) {
                upperBound = ((AnnotatedTypeVariable) upperBound).getUpperBound();
            } else {
                return isWildcard && upperBound.hasAnnotationInHierarchy(NONNULL);
            }
            isWildcard = true;
        }
    }

    /**
     * Returns true if the return type of {@code getMethod} is the type variable that its class
     * passes to {@code Map} as the value type. For example, this is true for {@code HashMap.get},
     * but not for an override that returns {@code W} in {@code class C<V, W extends V> extends
     * HashMap<String, V>}: {@code W} can be instantiated with a non-null type although {@code V} is
     * instantiated with a nullable one.
     *
     * <p>This compares the declarations rather than the types at an invocation, where a wildcard
     * type argument is captured separately for the receiver and for the result.
     *
     * @param getMethod {@code Map.get} or a method that overrides it
     * @return true if {@code getMethod} returns the value type of its class
     */
    private boolean returnsMapValueType(ExecutableElement getMethod) {
        TypeMirror returnType = getMethod.getReturnType();
        if (returnType.getKind() != TypeKind.TYPEVAR) {
            return false;
        }
        TypeElement classElement = ElementUtils.enclosingTypeElement(getMethod);
        AnnotatedTypeMirror declaredValueType =
                getMapValueType(asMap(nullnessTypeFactory.getFrozenAnnotatedType(classElement)));
        return declaredValueType.getKind() == TypeKind.TYPEVAR
                && ((TypeVariable) returnType)
                        .asElement()
                        .equals(((TypeVariable) declaredValueType.getUnderlyingType()).asElement());
    }

    @Override
    protected @Nullable CFValue finishValue(@Nullable CFValue value, NullnessNoInitStore store) {
        value = super.finishValue(value, store);
        return resolvePolyNull(value, store.isPolyNullNull());
    }

    @Override
    protected @Nullable CFValue finishValue(
            @Nullable CFValue value, NullnessNoInitStore thenStore, NullnessNoInitStore elseStore) {
        value = super.finishValue(value, thenStore, elseStore);
        return resolvePolyNull(value, thenStore.isPolyNullNull() && elseStore.isPolyNullNull());
    }

    /**
     * Where the current invocation is known to instantiate {@code @PolyNull} as {@code @Nullable},
     * the two qualifiers denote the same type, so this gives a {@code @Nullable} value the
     * {@code @PolyNull} form, which is compatible with a {@code @PolyNull} variable, parameter, or
     * return type. For example:
     *
     * <pre>
     * &#64;PolyNull String foo(@PolyNull String param) {
     *     if (param == null) {
     *         // This invocation instantiates @PolyNull as @Nullable, so null has type @PolyNull.
     *         param = null;
     *     }
     *     return param;
     * }
     * </pre>
     *
     * @param value a value, or null
     * @param polyNullNull whether the current invocation is known to instantiate {@code @PolyNull}
     *     as {@code @Nullable}
     * @return {@code value} in the {@code @PolyNull} form if {@code polyNullNull} holds and it is
     *     {@code @Nullable}, otherwise {@code value} itself
     */
    private @Nullable CFValue resolvePolyNull(@Nullable CFValue value, boolean polyNullNull) {
        if (!polyNullNull || value == null || !value.getAnnotations().contains(NULLABLE)) {
            return value;
        }
        AnnotationMirrorSet resolvedAnnos = new AnnotationMirrorSet(value.getAnnotations());
        resolvedAnnos.remove(NULLABLE);
        resolvedAnnos.add(POLYNULL);
        return analysis.createAbstractValue(resolvedAnnos, value.getUnderlyingType());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Furthermore, this method refines the type to {@code NonNull} for the appropriate branch if
     * an expression is compared to the {@code null} literal (listed as case 1 in the class
     * description).
     */
    @Override
    protected TransferResult<CFValue, NullnessNoInitStore> strengthenAnnotationOfEqualTo(
            TransferResult<CFValue, NullnessNoInitStore> res,
            Node firstNode,
            Node secondNode,
            CFValue firstValue,
            CFValue secondValue,
            boolean notEqualTo) {
        res =
                super.strengthenAnnotationOfEqualTo(
                        res, firstNode, secondNode, firstValue, secondValue, notEqualTo);
        if (firstNode instanceof NullLiteralNode) {
            NullnessNoInitStore thenStore = res.getThenStore();
            NullnessNoInitStore elseStore = res.getElseStore();

            List<Node> secondParts = splitAssignments(secondNode);
            for (Node secondPart : secondParts) {
                JavaExpression secondInternal = JavaExpression.fromNode(secondPart);
                if (CFAbstractStore.canInsertJavaExpression(secondInternal)) {
                    if (notEqualTo) {
                        thenStore.insertValue(secondInternal, NONNULL);
                    } else {
                        elseStore.insertValue(secondInternal, NONNULL);
                    }
                }
            }

            if (secondValue != null
                    && nullnessTypeFactory.containsSameByClass(
                            secondValue.getAnnotations(), PolyNull.class)) {
                if (notEqualTo) {
                    elseStore.setPolyNullNull(true);
                } else {
                    thenStore.setPolyNullNull(true);
                }
            }

            return new ConditionalTransferResult<>(res.getResultValue(), thenStore, elseStore);
        }
        return res;
    }

    @Override
    public TransferResult<CFValue, NullnessNoInitStore> visitArrayAccess(
            ArrayAccessNode n, TransferInput<CFValue, NullnessNoInitStore> p) {
        TransferResult<CFValue, NullnessNoInitStore> result = super.visitArrayAccess(n, p);
        makeNonNull(result, n.getArray());
        return result;
    }

    @Override
    public TransferResult<CFValue, NullnessNoInitStore> visitInstanceOf(
            InstanceOfNode n, TransferInput<CFValue, NullnessNoInitStore> p) {
        TransferResult<CFValue, NullnessNoInitStore> result = super.visitInstanceOf(n, p);
        NullnessNoInitStore thenStore = result.getThenStore();
        NullnessNoInitStore elseStore = result.getElseStore();
        makeNonNull(thenStore, n.getOperand());
        return new ConditionalTransferResult<>(result.getResultValue(), thenStore, elseStore);
    }

    @Override
    public TransferResult<CFValue, NullnessNoInitStore> visitMethodAccess(
            MethodAccessNode n, TransferInput<CFValue, NullnessNoInitStore> p) {
        TransferResult<CFValue, NullnessNoInitStore> result = super.visitMethodAccess(n, p);
        // The receiver of an instance method access is non-null. A static method access does not
        // ensure that the receiver is non-null.
        if (!n.isStatic()) {
            makeNonNull(result, n.getReceiver());
        }
        return result;
    }

    @Override
    public TransferResult<CFValue, NullnessNoInitStore> visitFieldAccess(
            FieldAccessNode n, TransferInput<CFValue, NullnessNoInitStore> p) {
        TransferResult<CFValue, NullnessNoInitStore> result = super.visitFieldAccess(n, p);
        // The receiver of an instance field access is non-null. A static field access does not
        // ensure that the receiver is non-null.
        if (!n.isStatic()) {
            makeNonNull(result, n.getReceiver());
        }
        return result;
    }

    @Override
    public TransferResult<CFValue, NullnessNoInitStore> visitThrow(
            ThrowNode n, TransferInput<CFValue, NullnessNoInitStore> p) {
        TransferResult<CFValue, NullnessNoInitStore> result = super.visitThrow(n, p);
        makeNonNull(result, n.getExpression());
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * <p>When the conservativeArgumentNullnessAfterInvocation flag is turned off, the receiver and
     * arguments that are passed to non-null parameters in a method call or constructor invocation
     * are unsoundly assumed to be non-null after the invocation.
     *
     * <p>When the flag is turned on, the analysis is more conservative by checking the method is
     * SideEffectFree or the receiver is unassignable. Only if either one of the two is true, is the
     * receiver made non-null. Similar logic is applied to the arguments of the invocation.
     *
     * <p>Provided that m is of a type that implements interface java.util.Map:
     *
     * <ul>
     *   <li>Given a call m.get(k), if k is @KeyFor("m"), then the result has m's value type: it
     *       is @NonNull, in the thenStore and elseStore of the transfer result, if the value type
     *       is, and it is V, not @Nullable V, if the value type is a type variable V. If m's key
     *       type is @NonNull, k must also be non-null, because null is not a key of m.
     *   <li>Given a call m.containsKey(k), if m's key type is @NonNull, then k is @NonNull in the
     *       thenStore of the transfer result.
     * </ul>
     *
     * <p>Provided that q is of a type that implements interface java.util.Queue:
     *
     * <ul>
     *   <li>Given a call q.isEmpty(), q is known to be non-empty in the elseStore of the transfer
     *       result.
     *   <li>Given a call q.poll() or q.peek() (or the corresponding Deque methods), if q is known
     *       to be non-empty and q's element type is @NonNull, then the result is @NonNull.
     * </ul>
     */
    @Override
    public TransferResult<CFValue, NullnessNoInitStore> visitMethodInvocation(
            MethodInvocationNode n, TransferInput<CFValue, NullnessNoInitStore> in) {
        Node receiver = n.getTarget().getReceiver();
        JavaExpression receiverExpr = JavaExpression.fromNode(receiver);
        // Capture whether the queue is known to be non-empty before the superclass mutates the
        // store when handling side effects.
        boolean isNonEmptyQueuePollOrPeek =
                (nullnessTypeFactory.isQueuePoll(n) || nullnessTypeFactory.isQueuePeek(n))
                        && receiverExpr != null
                        && in.getRegularStore().isQueueNonEmpty(receiverExpr);

        TransferResult<CFValue, NullnessNoInitStore> result = super.visitMethodInvocation(n, in);

        MethodInvocationTree tree = n.getTree();
        ExecutableElement method = TreeUtils.elementFromUse(tree);

        boolean isMethodSideEffectFree =
                nullnessTypeFactory.isSideEffectFree(method)
                        || PurityUtils.isSideEffectFree(nullnessTypeFactory, method);
        if (nonNullAssumptionAfterInvocation
                || isMethodSideEffectFree
                || !JavaExpression.fromNode(receiver).isAssignableByOtherCode()) {
            // Make receiver non-null.
            makeNonNull(result, receiver);
        }

        // For all formal parameters with a non-null annotation, make the actual argument non-null.
        // The point of this is to prevent cascaded errors -- the Nullness Checker will issue a
        // warning for the method invocation, but not for subsequent uses of the argument.  See test
        // case FlowNullness.java.
        AnnotatedExecutableType methodType = nullnessTypeFactory.getFrozenAnnotatedType(method);
        List<AnnotatedTypeMirror> methodParams = methodType.getParameterTypes();
        List<? extends ExpressionTree> methodArgs = tree.getArguments();
        for (int i = 0; i < methodParams.size() && i < methodArgs.size(); ++i) {
            if (methodParams.get(i).hasAnnotation(NONNULL)
                    && (nonNullAssumptionAfterInvocation
                            || isMethodSideEffectFree
                            || !JavaExpression.fromTree(methodArgs.get(i))
                                    .isAssignableByOtherCode())) {
                makeNonNull(result, n.getArgument(i));
            }
        }

        // Refine the result if n is an invocation of Map.get and the argument is a key for the
        // map. null is not a key of a map whose key type is non-null, so for such a map the
        // argument must also be non-null: a null may have a @KeyFor type without being a key, as a
        // field that is not initialized.
        if (nullnessTypeFactory.isMapGet(n)) {
            if (keyForTypeFactory == null) {
                if (assumeKeyFor) {
                    refineMapGet(result, n, asMap(nullnessTypeFactory.getReceiverType(tree)));
                }
            } else if (keyForTypeFactory.isKeyForMap(
                    JavaExpression.fromNode(receiver).toString(), methodArgs.get(0))) {
                AnnotatedDeclaredType mapType = asMap(nullnessTypeFactory.getReceiverType(tree));
                if (!isKeyTypeNonNull(mapType)
                        || methodParams.get(0).hasAnnotation(NONNULL)
                        || isNonNull(in, n.getArgument(0))) {
                    refineMapGet(result, n, mapType);
                }
            }
        }

        // null is not a key of a map whose key type is non-null, so an argument for which
        // containsKey returns true is non-null.
        if (nullnessTypeFactory.isMapContainsKey(n)
                && isKeyTypeNonNull(asMap(nullnessTypeFactory.getReceiverType(tree)))) {
            // For a regular result, getElseStore returns a copy of the store.
            NullnessNoInitStore thenStore = result.getThenStore();
            NullnessNoInitStore elseStore = result.getElseStore();
            makeNonNull(thenStore, n.getArgument(0));
            result = new ConditionalTransferResult<>(result.getResultValue(), thenStore, elseStore);
        }

        // Handle Collection.isEmpty(): mark receiver as non-empty in the false branch. Restricted
        // to Queue/Deque receivers, since that is the only place this information is consulted,
        // to avoid needless bookkeeping for every List/Set/... isEmpty() call.
        if (nullnessTypeFactory.isCollectionIsEmpty(n)
                && receiverExpr != null
                && TypesUtils.isErasedSubtype(
                        receiver.getType(), QUEUE_TYPE.getUnderlyingType(), analysis.getTypes())) {
            NullnessNoInitStore thenStore = result.getThenStore();
            NullnessNoInitStore elseStore = result.getElseStore();
            elseStore.markQueueAsNonEmpty(receiverExpr);
            return new ConditionalTransferResult<>(result.getResultValue(), thenStore, elseStore);
        }

        // Refine result to @NonNull if n is an invocation of Queue.poll() or Queue.peek(), the
        // receiver is known to be non-empty, and the Queue element type is @NonNull.
        if (isNonEmptyQueuePollOrPeek) {
            AnnotatedTypeMirror receiverType = nullnessTypeFactory.getReceiverType(n.getTree());
            if (isElementTypeNonNull(receiverType)) {
                makeNonNull(result, n);
                refineToNonNull(result);
            }
        }

        return result;
    }

    /**
     * Returns true if the value of {@code node} is non-null: either dataflow refined it to
     * {@code @NonNull}, or its type is {@code @NonNull}, as for a type variable with a non-null
     * upper bound.
     *
     * @param in the transfer input
     * @param node a node
     * @return true if the value of {@code node} is non-null
     */
    private boolean isNonNull(TransferInput<CFValue, NullnessNoInitStore> in, Node node) {
        CFValue value = in.getValueOfSubNode(node);
        if (value != null && AnnotationUtils.containsSame(value.getAnnotations(), NONNULL)) {
            return true;
        }
        Tree tree = node.getTree();
        if (tree == null) {
            return false;
        }
        AnnotationMirror anno =
                nullnessTypeFactory
                        .getAnnotatedType(tree)
                        .getEffectiveAnnotationInHierarchy(NONNULL);
        return anno != null && AnnotationUtils.areSame(anno, NONNULL);
    }

    /**
     * Returns {@code mapOrSubtype} viewed as a {@code Map}.
     *
     * @param mapOrSubtype the Map type, or a subtype
     * @return {@code mapOrSubtype} as a {@code Map}
     */
    private AnnotatedDeclaredType asMap(AnnotatedTypeMirror mapOrSubtype) {
        return AnnotatedTypes.asSuper(nullnessTypeFactory, mapOrSubtype, MAP_TYPE);
    }

    /**
     * Returns true if the key type (the K type argument) of {@code mapType} is non-null. For a type
     * variable or wildcard, that requires a non-null upper bound.
     *
     * @param mapType a {@code Map} type
     * @return true if the key type of {@code mapType} is non-null
     */
    private boolean isKeyTypeNonNull(AnnotatedDeclaredType mapType) {
        if (mapType.getTypeArguments().size() != 2) {
            return false;
        }
        AnnotationMirror anno =
                mapType.getTypeArguments().get(0).getEffectiveAnnotationInHierarchy(NONNULL);
        return anno != null && AnnotationUtils.areSame(anno, NONNULL);
    }

    /**
     * Returns the value type (the V type argument) of {@code mapType}.
     *
     * @param mapType a {@code Map} type
     * @return the value type of {@code mapType}
     */
    private AnnotatedTypeMirror getMapValueType(AnnotatedDeclaredType mapType) {
        int numTypeArguments = mapType.getTypeArguments().size();
        if (numTypeArguments != 2) {
            throw new TypeSystemError(
                    "Wrong number %d of type arguments: %s", numTypeArguments, mapType);
        }
        return mapType.getTypeArguments().get(1);
    }

    /**
     * Returns true if queueType's element type (the E type argument to Queue) is @NonNull.
     *
     * @param queueOrSubtype the Queue type, or a subtype
     * @return true if queueType's element type is @NonNull
     */
    private boolean isElementTypeNonNull(@Nullable AnnotatedTypeMirror queueOrSubtype) {
        if (queueOrSubtype == null) {
            return false;
        }
        AnnotatedDeclaredType queueType =
                AnnotatedTypes.asSuper(nullnessTypeFactory, queueOrSubtype, QUEUE_TYPE);
        if (queueType == null
                || queueType.isUnderlyingTypeRaw()
                || queueType.getTypeArguments().size() != 1) {
            return false;
        }
        AnnotatedTypeMirror elementType = queueType.getTypeArguments().get(0);
        return elementType.hasEffectiveAnnotation(NONNULL);
    }
}
