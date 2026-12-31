package org.checkerframework.checker.nullness;

import com.sun.source.tree.ExpressionTree;

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.cfg.node.ArrayAccessNode;
import org.checkerframework.dataflow.cfg.node.FieldAccessNode;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.framework.flow.CFAbstractStore;
import org.checkerframework.framework.flow.CFAbstractTransfer;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.ExecutableElement;

/**
 * The transfer function of the Map Key Checker. The contracts of {@code java.util.Map.put} and
 * {@code java.util.Map.containsKey} in the annotated JDK add a {@code @KeyFor} annotation to the
 * key.
 */
public class KeyForTransfer extends CFAbstractTransfer<KeyForValue, KeyForStore, KeyForTransfer> {

    /** The type factory. */
    private final KeyForAnnotatedTypeFactory factory;

    /**
     * Creates a new KeyForTransfer.
     *
     * @param analysis the analysis
     */
    public KeyForTransfer(KeyForAnalysis analysis) {
        super(analysis);
        this.factory = (KeyForAnnotatedTypeFactory) analysis.getTypeFactory();
    }

    @Override
    protected void processPostconditions(
            Node invocationNode,
            KeyForStore store,
            ExecutableElement executableElement,
            ExpressionTree invocationTree) {
        if (invocationNode instanceof MethodInvocationNode
                && !factory.getContractsFromMethod()
                        .getPostconditions(executableElement)
                        .isEmpty()) {
            storeDeclaredKeys((MethodInvocationNode) invocationNode, store);
        }
        super.processPostconditions(invocationNode, store, executableElement, invocationTree);
    }

    @Override
    protected void processConditionalPostconditions(
            MethodInvocationNode invocationNode,
            ExecutableElement methodElement,
            ExpressionTree invocationTree,
            KeyForStore thenStore,
            KeyForStore elseStore) {
        if (!factory.getContractsFromMethod()
                .getConditionalPostconditions(methodElement)
                .isEmpty()) {
            storeDeclaredKeys(invocationNode, thenStore);
            storeDeclaredKeys(invocationNode, elseStore);
        }
        super.processConditionalPostconditions(
                invocationNode, methodElement, invocationTree, thenStore, elseStore);
    }

    /**
     * Stores the {@code @KeyFor} annotation in the declared type of each argument that is a field
     * or an array element and has no value in the store.
     *
     * <p>A postcondition is combined with the value in the store. Without that value, {@code
     * m2.containsKey(this.f)} would give a field of type {@code @KeyFor("m1") String} only the
     * annotation {@code @KeyFor("m2")}, which would not refine the declared type.
     *
     * @param invocationNode a method call
     * @param store the store to add to
     */
    private void storeDeclaredKeys(MethodInvocationNode invocationNode, KeyForStore store) {
        for (Node argument : invocationNode.getArguments()) {
            if (!(argument instanceof FieldAccessNode || argument instanceof ArrayAccessNode)
                    || argument.getTree() == null) {
                continue;
            }
            JavaExpression je = JavaExpression.fromNode(argument);
            if (!CFAbstractStore.canInsertJavaExpression(je) || store.getValue(je) != null) {
                continue;
            }
            AnnotationMirror keyFor =
                    factory.getAnnotatedTypeLhs(argument.getTree())
                            .getEffectiveAnnotation(KeyFor.class);
            if (keyFor != null) {
                store.insertValue(je, keyFor);
            }
        }
    }
}
