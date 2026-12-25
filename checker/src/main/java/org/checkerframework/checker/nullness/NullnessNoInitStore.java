package org.checkerframework.checker.nullness;

import com.sun.source.tree.MethodInvocationTree;

import org.checkerframework.checker.initialization.InitializationAnnotatedTypeFactory;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.visualize.CFGVisualizer;
import org.checkerframework.dataflow.expression.ArrayAccess;
import org.checkerframework.dataflow.expression.FieldAccess;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionScanner;
import org.checkerframework.dataflow.expression.MethodCall;
import org.checkerframework.dataflow.util.PurityUtils;
import org.checkerframework.framework.flow.CFAbstractAnalysis;
import org.checkerframework.framework.flow.CFAbstractStore;
import org.checkerframework.framework.flow.CFValue;
import org.checkerframework.framework.qual.MonotonicQualifier;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.javacutil.TreeUtils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/**
 * In addition to the base class behavior, tracks whether the current invocation is known to
 * instantiate {@link PolyNull} as {@link Nullable}, and tracks which queue or deque receiver
 * expressions are known to be non-empty.
 */
public class NullnessNoInitStore extends CFAbstractStore<CFValue, NullnessNoInitStore> {

    /**
     * True if, at this point, the current invocation is known to instantiate {@link PolyNull} as
     * {@link Nullable}, because a {@link PolyNull} expression was found to be null. False if that
     * is not known. No knowledge of an instantiation as {@code @NonNull} is tracked: the current
     * values of the parameters would show it only if no {@link PolyNull} parameter were reassigned
     * and none had a nested {@link PolyNull}.
     */
    private boolean isPolyNullNull;

    /**
     * Maps each field that is known to be initialized along the current flow path to the value it
     * takes on after a non-pure method call, namely its declared type. Used by {@link
     * #newFieldValueAfterMethodCall(FieldAccess, GenericAnnotatedTypeFactory, CFValue)} to avoid
     * re-evaluating the expensive {@link
     * InitializationAnnotatedTypeFactory#isInitialized(org.checkerframework.framework.type.GenericAnnotatedTypeFactory,
     * org.checkerframework.framework.flow.CFAbstractValue,
     * javax.lang.model.element.VariableElement)} check once a field is known to be initialized.
     *
     * <p>This is a path-local memoization cache, not part of the store's abstract state, so it is
     * deliberately excluded from {@link #leastUpperBound}, {@link #equals}, and {@link #hashCode}.
     * See those methods for why the exclusion is sound.
     */
    private @Nullable Map<FieldAccess, CFValue> initializedFieldValueCache;

    /**
     * Receivers that are currently known to be non-empty queues.
     *
     * <p>Null if no queues are known to be non-empty, to avoid allocation overhead on empty stores.
     */
    protected @Nullable Set<JavaExpression> nonEmptyQueueReceivers;

    /**
     * Create a NullnessStore.
     *
     * @param analysis the analysis class this store belongs to
     * @param sequentialSemantics should the analysis use sequential Java semantics (i.e., assume
     *     that only one thread is running at all times)?
     */
    public NullnessNoInitStore(
            CFAbstractAnalysis<CFValue, NullnessNoInitStore, ?> analysis,
            boolean sequentialSemantics) {
        super(analysis, sequentialSemantics);
        isPolyNullNull = false;
        nonEmptyQueueReceivers = null;
    }

    /**
     * Create a NullnessStore (copy constructor).
     *
     * @param s a store to copy
     */
    public NullnessNoInitStore(NullnessNoInitStore s) {
        super(s);
        isPolyNullNull = s.isPolyNullNull;
        if (s.initializedFieldValueCache != null) {
            initializedFieldValueCache = s.initializedFieldValueCache;
        }
        if (s.nonEmptyQueueReceivers != null && !s.nonEmptyQueueReceivers.isEmpty()) {
            nonEmptyQueueReceivers = new HashSet<>(s.nonEmptyQueueReceivers);
        }
    }

    /**
     * Marks the receiver as a queue known to be non-empty.
     *
     * @param receiver a queue receiver expression
     */
    public void markQueueAsNonEmpty(JavaExpression receiver) {
        if (nonEmptyQueueReceivers == null) {
            nonEmptyQueueReceivers = new HashSet<>(4);
        }
        if (nonEmptyQueueReceivers.add(receiver)) {
            hashCodeCache = 0;
        }
    }

    /**
     * Returns true if the receiver is known to be a non-empty queue.
     *
     * @param receiver a queue receiver expression
     * @return true if the receiver is known to be a non-empty queue
     */
    public boolean isQueueNonEmpty(JavaExpression receiver) {
        return nonEmptyQueueReceivers != null && nonEmptyQueueReceivers.contains(receiver);
    }

    @Override
    public void updateForAssignment(Node n, @Nullable CFValue val) {
        super.updateForAssignment(n, val);
        if (nonEmptyQueueReceivers != null && !nonEmptyQueueReceivers.isEmpty()) {
            JavaExpression expr = JavaExpression.fromNode(n);
            if (expr != null) {
                if (nonEmptyQueueReceivers.removeIf(receiver -> mayDependOn(receiver, expr))) {
                    hashCodeCache = 0;
                    if (nonEmptyQueueReceivers.isEmpty()) {
                        nonEmptyQueueReceivers = null;
                    }
                }
            }
        }
    }

    /**
     * Returns true if an assignment to {@code assigned} may change the value of {@code expression}.
     *
     * @param expression an expression
     * @param assigned the expression on the left-hand side of an assignment
     * @return true if an assignment to {@code assigned} may change the value of {@code expression}
     */
    private static boolean mayDependOn(JavaExpression expression, JavaExpression assigned) {
        if (assigned instanceof FieldAccess || assigned instanceof ArrayAccess) {
            return new HeapDependencyScanner().mayDependOn(expression, assigned);
        }
        return expression.containsSyntacticEqualJavaExpression(assigned);
    }

    /**
     * Determines whether an assignment to a field or an array element may change the value of an
     * expression, also if the expression accesses the field or the array in another way than the
     * assignment does. It may change
     *
     * <ul>
     *   <li>each access to the same field, such as {@code C.f} and {@code Sub.f} for a static field
     *       or {@code a.f} and {@code b.f} for an instance field,
     *   <li>each array element that can be the same one; see {@link #canBeSameElement}, and
     *   <li>the result of each method call.
     * </ul>
     *
     * The parameter of the visit methods is the assigned field access or array access.
     */
    private static class HeapDependencyScanner extends JavaExpressionScanner<JavaExpression> {

        /** True if a part of the expression that the assignment may change has been found. */
        private boolean found = false;

        /**
         * Returns true if an assignment to {@code assigned} may change the value of {@code
         * expression}.
         *
         * @param expression an expression
         * @param assigned a field access or an array access
         * @return true if an assignment to {@code assigned} may change the value of {@code
         *     expression}
         */
        boolean mayDependOn(JavaExpression expression, JavaExpression assigned) {
            scan(expression, assigned);
            return found;
        }

        @Override
        protected Void visitFieldAccess(FieldAccess fieldAccess, JavaExpression assigned) {
            if (assigned instanceof FieldAccess
                    && fieldAccess.getField().equals(((FieldAccess) assigned).getField())) {
                found = true;
                return null;
            }
            return super.visitFieldAccess(fieldAccess, assigned);
        }

        @Override
        protected Void visitArrayAccess(ArrayAccess arrayAccess, JavaExpression assigned) {
            if (assigned instanceof ArrayAccess
                    && canBeSameElement(arrayAccess.getType(), assigned.getType())) {
                found = true;
                return null;
            }
            return super.visitArrayAccess(arrayAccess, assigned);
        }

        @Override
        protected Void visitMethodCall(MethodCall methodCall, JavaExpression assigned) {
            found = true;
            return null;
        }

        /**
         * Returns true if elements of two arrays can be the same element, given their types. Two
         * arrays of references can always be the same array: for example, {@code Queue[]} and
         * {@code List[]} can both denote an array of type {@code LinkedList[]}, although neither
         * type is a subtype of the other. So {@link #canAlias} is not sufficient.
         *
         * @param type1 the type of an array element
         * @param type2 the type of an array element
         * @return true if the two elements can be the same element
         */
        private static boolean canBeSameElement(TypeMirror type1, TypeMirror type2) {
            TypeKind kind1 = type1.getKind();
            TypeKind kind2 = type2.getKind();
            return kind1 == kind2 || !(kind1.isPrimitive() || kind2.isPrimitive());
        }
    }

    @Override
    public void updateForMethodCall(
            MethodInvocationNode methodInvocationNode,
            GenericAnnotatedTypeFactory<CFValue, NullnessNoInitStore, ?, ?> atypeFactory,
            CFValue val) {
        super.updateForMethodCall(methodInvocationNode, atypeFactory, val);

        // Conservatively invalidate all non-empty queue information for side-effecting method
        // calls.
        if (nonEmptyQueueReceivers != null && !nonEmptyQueueReceivers.isEmpty()) {
            MethodInvocationTree tree = methodInvocationNode.getTree();
            ExecutableElement method = TreeUtils.elementFromUse(tree);
            boolean hasSideEffect =
                    !(atypeFactory.isSideEffectFree(method)
                            || PurityUtils.isSideEffectFree(atypeFactory, method));
            if (hasSideEffect) {
                nonEmptyQueueReceivers = null;
                hashCodeCache = 0;
            }
        }
    }

    @Override
    protected CFValue newFieldValueAfterMethodCall(
            FieldAccess fieldAccess,
            GenericAnnotatedTypeFactory<CFValue, NullnessNoInitStore, ?, ?> atypeFactory,
            CFValue value) {
        // If the field is unassignable, it cannot change, so keep its current value. Unassignable
        // fields are handled before initialized ones because a field that is both unassignable and
        // initialized may have a stale, less-refined value in the cache.
        if (!fieldAccess.isAssignableByOtherCode()) {
            return value;
        }

        if (initializedFieldValueCache == null) {
            initializedFieldValueCache = new HashMap<>(4);
        }

        // An initialized field can change but cannot become uninitialized, so after the call it
        // takes on a value based on its declared type.
        if (initializedFieldValueCache.containsKey(fieldAccess)) {
            return initializedFieldValueCache.get(fieldAccess);
        } else if (InitializationAnnotatedTypeFactory.isInitialized(
                        atypeFactory, value, fieldAccess.getField())
                && atypeFactory
                        .getAnnotationWithMetaAnnotation(
                                fieldAccess.getField(), MonotonicQualifier.class)
                        .isEmpty()) {
            CFValue newValue =
                    analysis.createAbstractValue(
                            atypeFactory.getAnnotatedType(fieldAccess.getField()).getAnnotations(),
                            value.getUnderlyingType());
            initializedFieldValueCache.put(fieldAccess, newValue);
            return newValue;
        }

        // If the field has a monotonic annotation, we use the superclass's
        // handling of monotonic annotations.
        return super.newMonotonicFieldValueAfterMethodCall(fieldAccess, atypeFactory, value);
    }

    @Override
    public NullnessNoInitStore leastUpperBound(NullnessNoInitStore other) {
        if (this.equals(other)) {
            return this.copy();
        }
        NullnessNoInitStore lub = super.leastUpperBound(other);
        lub.isPolyNullNull = isPolyNullNull && other.isPolyNullNull;
        if (nonEmptyQueueReceivers != null && other.nonEmptyQueueReceivers != null) {
            Set<JavaExpression> common = new HashSet<>(nonEmptyQueueReceivers);
            common.retainAll(other.nonEmptyQueueReceivers);
            lub.nonEmptyQueueReceivers = common.isEmpty() ? null : common;
        } else {
            lub.nonEmptyQueueReceivers = null;
        }
        // initializedFieldValueCache is intentionally not merged into lub. It is a path-local memo,
        // and a field known to be initialized along one branch need not be initialized in the
        // merged store, so dropping it is required for soundness; lub starts as an empty store, so
        // its cache is null and gets repopulated on demand.
        return lub;
    }

    @Override
    protected boolean supersetOf(CFAbstractStore<CFValue, NullnessNoInitStore> o) {
        if (!(o instanceof NullnessNoInitStore)) {
            return false;
        }
        NullnessNoInitStore other = (NullnessNoInitStore) o;
        if (other.isPolyNullNull != isPolyNullNull) {
            return false;
        }
        if (other.nonEmptyQueueReceivers != null && !other.nonEmptyQueueReceivers.isEmpty()) {
            if (nonEmptyQueueReceivers == null
                    || !nonEmptyQueueReceivers.containsAll(other.nonEmptyQueueReceivers)) {
                return false;
            }
        }
        return super.supersetOf(other);
    }

    @Override
    protected String internalVisualize(CFGVisualizer<CFValue, NullnessNoInitStore, ?> viz) {
        String res =
                super.internalVisualize(viz)
                        + viz.getSeparator()
                        + viz.visualizeStoreKeyVal("isPolyNullNull", isPolyNullNull);
        if (nonEmptyQueueReceivers != null && !nonEmptyQueueReceivers.isEmpty()) {
            res +=
                    viz.getSeparator()
                            + viz.visualizeStoreKeyVal(
                                    "nonEmptyQueueReceivers", nonEmptyQueueReceivers);
        }
        return res;
    }

    /**
     * Returns true if, at this point, the current invocation is known to instantiate {@link
     * PolyNull} as {@link Nullable}.
     *
     * @return true if, at this point, the current invocation is known to instantiate {@link
     *     PolyNull} as {@link Nullable}
     */
    public boolean isPolyNullNull() {
        return isPolyNullNull;
    }

    /**
     * Sets whether, at this point, the current invocation is known to instantiate {@link PolyNull}
     * as {@link Nullable}.
     *
     * @param isPolyNullNull whether, at this point, the current invocation is known to instantiate
     *     {@link PolyNull} as {@link Nullable}
     */
    public void setPolyNullNull(boolean isPolyNullNull) {
        this.isPolyNullNull = isPolyNullNull;
        hashCodeCache = 0;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof NullnessNoInitStore)) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }
        NullnessNoInitStore other = (NullnessNoInitStore) o;
        // initializedFieldValueCache is not compared: it is a path-local memo, not part of the
        // store's abstract state. Two stores that are otherwise equal denote the same abstract
        // value regardless of what either has cached, and each cache entry is recomputable from the
        // field's declaration, so ignoring it here (and in hashCode) is sound.
        boolean thisEmpty = nonEmptyQueueReceivers == null || nonEmptyQueueReceivers.isEmpty();
        boolean otherEmpty =
                other.nonEmptyQueueReceivers == null || other.nonEmptyQueueReceivers.isEmpty();
        if (thisEmpty != otherEmpty) {
            return false;
        }
        if (!thisEmpty && !Objects.equals(nonEmptyQueueReceivers, other.nonEmptyQueueReceivers)) {
            return false;
        }
        return isPolyNullNull == other.isPolyNullNull;
    }

    /** The cached hash code. */
    private int hashCodeCache = 0;

    @Override
    public int hashCode() {
        if (hashCodeCache == 0) {
            int h = super.hashCode();
            h = 31 * h + (isPolyNullNull ? 1 : 0);
            if (nonEmptyQueueReceivers != null && !nonEmptyQueueReceivers.isEmpty()) {
                h = 31 * h + nonEmptyQueueReceivers.hashCode();
            }
            hashCodeCache = h == 0 ? 1 : h;
        }
        return hashCodeCache;
    }
}
