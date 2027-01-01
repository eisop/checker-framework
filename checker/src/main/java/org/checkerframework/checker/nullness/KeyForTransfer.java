package org.checkerframework.checker.nullness;

import com.sun.source.tree.ExpressionTree;

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.cfg.node.ArrayAccessNode;
import org.checkerframework.dataflow.cfg.node.FieldAccessNode;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.ObjectCreationNode;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.framework.flow.CFAbstractStore;
import org.checkerframework.framework.flow.CFAbstractTransfer;

import java.util.List;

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
        List<Node> arguments =
                invocationNode instanceof MethodInvocationNode
                        ? ((MethodInvocationNode) invocationNode).getArguments()
                        : ((ObjectCreationNode) invocationNode).getArguments();
        if (containsFieldOrArrayElement(arguments)
                && !factory.getContractsFromMethod()
                        .getPostconditions(executableElement)
                        .isEmpty()) {
            storeDeclaredKeys(arguments, store);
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
        List<Node> arguments = invocationNode.getArguments();
        if (containsFieldOrArrayElement(arguments)
                && !factory.getContractsFromMethod()
                        .getConditionalPostconditions(methodElement)
                        .isEmpty()) {
            storeDeclaredKeys(arguments, thenStore);
            storeDeclaredKeys(arguments, elseStore);
        }
        super.processConditionalPostconditions(
                invocationNode, methodElement, invocationTree, thenStore, elseStore);
    }

    /**
     * Returns true if one of the given arguments is a field or an array element. This cheap check
     * avoids looking up the contracts of the invoked method for most invocations.
     *
     * @param arguments the arguments of an invocation
     * @return true if one of {@code arguments} is a field or an array element
     */
    private static boolean containsFieldOrArrayElement(List<Node> arguments) {
        for (Node argument : arguments) {
            if (isFieldOrArrayElement(argument)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if {@code node} is a field or an array element.
     *
     * @param node a node
     * @return true if {@code node} is a field or an array element
     */
    private static boolean isFieldOrArrayElement(Node node) {
        return node instanceof FieldAccessNode || node instanceof ArrayAccessNode;
    }

    /**
     * Stores the {@code @KeyFor} annotation in the declared type of each argument that is a field
     * or an array element and has no value in the store.
     *
     * <p>This is needed if the declared type of a field {@code f} is {@code @KeyFor("m1") String}.
     * After {@code m2.put(this.f, v)}, the value is a key for both maps. The postcondition of
     * {@code put} says only {@code @KeyFor("m2")}, which is not a subtype of the declared type. It
     * is combined with the value in the store, so the declared annotation must be there.
     *
     * @param arguments the arguments of an invocation
     * @param store the store to add to
     */
    private void storeDeclaredKeys(List<Node> arguments, KeyForStore store) {
        for (Node argument : arguments) {
            if (!isFieldOrArrayElement(argument) || argument.getTree() == null) {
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
