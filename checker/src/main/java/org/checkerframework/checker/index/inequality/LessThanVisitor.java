package org.checkerframework.checker.index.inequality;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.Tree;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.index.Subsequence;
import org.checkerframework.checker.index.upperbound.OffsetEquation;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.javacutil.TypeKindUtils;
import org.plumelib.util.CollectionsPlume;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.type.TypeKind;

/** The visitor for the Less Than Checker. */
public class LessThanVisitor extends BaseTypeVisitor<LessThanAnnotatedTypeFactory> {

    private static final @CompilerMessageKey String FROM_GT_TO = "from.gt.to";

    public LessThanVisitor(BaseTypeChecker checker) {
        super(checker);
    }

    @Override
    protected boolean commonAssignmentCheck(
            Tree varTree,
            ExpressionTree valueTree,
            @CompilerMessageKey String errorKey,
            Object... extraArgs) {

        boolean result = true;

        // check that when an assignment to a variable declared as @HasSubsequence(a, from, to)
        // occurs, from <= to.

        Subsequence subSeq =
                Subsequence.isResultOfAssignedValue(valueTree, getCurrentPath())
                        ? null
                        : Subsequence.getSubsequenceFromTree(varTree, atypeFactory);
        if (subSeq != null) {
            AnnotationMirror anm;
            try {
                anm =
                        atypeFactory.getAnnotationMirrorFromJavaExpressionString(
                                subSeq.from, varTree, getCurrentPath());
            } catch (JavaExpressionParseException e) {
                anm = null;
            }

            LessThanAnnotatedTypeFactory factory = getTypeFactory();

            if (anm == null || !factory.isLessThanOrEqual(anm, subSeq.to)) {
                // issue an error
                checker.reportError(
                        valueTree,
                        FROM_GT_TO,
                        subSeq.from,
                        subSeq.to,
                        anm == null ? "@LessThanUnknown" : anm,
                        subSeq.to,
                        subSeq.to);
                result = false;
            }
        }

        result = super.commonAssignmentCheck(varTree, valueTree, errorKey, extraArgs) && result;
        return result;
    }

    @Override
    protected boolean commonAssignmentCheck(
            AnnotatedTypeMirror varType,
            AnnotatedTypeMirror valueType,
            Tree valueTree,
            @CompilerMessageKey String errorKey,
            Object... extraArgs) {
        // If value is less than all expressions in the annotation in varType,
        // using the Value Checker, then skip the common assignment check.
        // Also skip the check if the only expression is "a + 1" and the valueTree is "a".
        List<String> expressions =
                getTypeFactory()
                        .getLessThanExpressions(
                                varType.getEffectiveAnnotationInHierarchy(
                                        atypeFactory.LESS_THAN_UNKNOWN));
        if (expressions != null) {
            boolean isLessThan = true;
            for (String expression : expressions) {
                if (!atypeFactory.isLessThanByValue(valueTree, expression, getCurrentPath())) {
                    isLessThan = false;
                }
            }
            if (!isLessThan && expressions.size() == 1) {
                String expression = expressions.get(0);
                if (expression.endsWith(" + 1")) {
                    String value = expression.substring(0, expression.length() - 4);
                    if (valueTree instanceof IdentifierTree) {
                        String id = ((IdentifierTree) valueTree).getName().toString();
                        if (id.equals(value)) {
                            isLessThan = true;
                        }
                    }
                }
            }

            if (isLessThan) {
                // Print the messages because super isn't called.
                commonAssignmentCheckStartDiagnostic(varType, valueType, valueTree);
                commonAssignmentCheckEndDiagnostic(
                        true, "isLessThan", varType, valueType, valueTree);
                // skip call to super, everything is OK.
                return true;
            }
        }
        return super.commonAssignmentCheck(varType, valueType, valueTree, errorKey, extraArgs);
    }

    @Override
    protected boolean isTypeCastSafe(AnnotatedTypeMirror castType, AnnotatedTypeMirror exprType) {
        List<String> castExpressions =
                getLessThanExpressions(
                        castType.getAnnotationInHierarchy(atypeFactory.LESS_THAN_UNKNOWN));
        List<String> exprExpressions =
                getLessThanExpressions(
                        exprType.getEffectiveAnnotationInHierarchy(atypeFactory.LESS_THAN_UNKNOWN));
        // Qualifiers are compared by the strings of their expressions, so add the expressions of
        // castType that have the same value as one of exprType.
        List<String> equalExpressions = new ArrayList<>();
        for (String castExpression : castExpressions) {
            for (String exprExpression : exprExpressions) {
                if (haveSameValue(castExpression, exprExpression)) {
                    equalExpressions.add(castExpression);
                    break;
                }
            }
        }
        if (!equalExpressions.isEmpty()) {
            CollectionsPlume.adjoinAll(equalExpressions, exprExpressions);
            exprType.replaceAnnotation(atypeFactory.createLessThanQualifier(equalExpressions));
        }

        return super.isTypeCastSafe(castType, exprType);
    }

    /**
     * Returns the expressions of a {@code @LessThan} annotation.
     *
     * @param lessThanAnno an annotation in the less than hierarchy, or null
     * @return the expressions of the annotation, or an empty list if it is null or has none
     */
    private List<String> getLessThanExpressions(@Nullable AnnotationMirror lessThanAnno) {
        List<String> expressions =
                lessThanAnno == null ? null : atypeFactory.getLessThanExpressions(lessThanAnno);
        return expressions == null ? Collections.emptyList() : expressions;
    }

    /**
     * Returns true if two expressions at the current location are known to have the same value.
     *
     * @param expression1 a Java expression
     * @param expression2 a Java expression
     * @return true if the expressions are known to have the same value
     */
    private boolean haveSameValue(String expression1, String expression2) {
        if (expression1.equals(expression2)) {
            return true;
        }
        JavaExpression je1;
        JavaExpression je2;
        try {
            je1 = atypeFactory.parseJavaExpressionString(expression1, getCurrentPath());
            je2 = atypeFactory.parseJavaExpressionString(expression2, getCurrentPath());
        } catch (JavaExpressionParseException e) {
            return false;
        }
        if (je1.equals(je2)) {
            return true;
        }
        // The operands of a sum can be reordered only if all additions are int additions. For
        // example, `a + b + 1L` and `a + 1L + b` differ if `a + b` overflows.
        if (!isInt(je1) || !isInt(je2)) {
            return false;
        }
        OffsetEquation equation1 = OffsetEquation.createOffsetFromJavaExpression(expression1);
        OffsetEquation equation2 = OffsetEquation.createOffsetFromJavaExpression(expression2);
        return !equation1.hasError() && equation1.equals(equation2);
    }

    /**
     * Returns true if the type of an expression is int or a narrower integral type.
     *
     * @param je a Java expression
     * @return true if the type of the expression is int or a narrower integral type
     */
    private static boolean isInt(JavaExpression je) {
        TypeKind kind = je.getType().getKind();
        return TypeKindUtils.isIntegral(kind) && kind != TypeKind.LONG;
    }
}
