package org.checkerframework.checker.index;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.UnaryTree;

import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.treeannotator.TreeAnnotator;

import javax.lang.model.element.AnnotationMirror;

/**
 * Gives the result of an arithmetic operation the top qualifier.
 *
 * <p>A bound on the operands is not a bound on the result: if {@code x} and {@code y} are less than
 * {@code z}, then {@code -x} and {@code x + y} need not be. By default, the framework gives the
 * result the least upper bound of the qualifiers of the operands. A transfer function can refine
 * the top qualifier for the operations that preserve a bound.
 */
public class ArithmeticTreeAnnotator extends TreeAnnotator {

    /** The top qualifier. */
    private final AnnotationMirror top;

    /**
     * Creates an ArithmeticTreeAnnotator.
     *
     * @param atypeFactory the type factory
     * @param top the top qualifier of its hierarchy
     */
    public ArithmeticTreeAnnotator(AnnotatedTypeFactory atypeFactory, AnnotationMirror top) {
        super(atypeFactory);
        this.top = top;
    }

    @Override
    public Void visitBinary(BinaryTree tree, AnnotatedTypeMirror type) {
        type.addMissingAnnotation(top);
        return null;
    }

    @Override
    public Void visitCompoundAssignment(CompoundAssignmentTree tree, AnnotatedTypeMirror type) {
        type.addMissingAnnotation(top);
        return null;
    }

    @Override
    public Void visitUnary(UnaryTree tree, AnnotatedTypeMirror type) {
        switch (tree.getKind()) {
            case UNARY_PLUS:
            case POSTFIX_INCREMENT:
            case POSTFIX_DECREMENT:
                // The result is the value of the operand.
                break;
            default:
                type.addMissingAnnotation(top);
                break;
        }
        return null;
    }
}
