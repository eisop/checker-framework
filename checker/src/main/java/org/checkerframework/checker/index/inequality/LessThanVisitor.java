package org.checkerframework.checker.index.inequality;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.Tree;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.index.Subsequence;
import org.checkerframework.checker.index.upperbound.OffsetEquation;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.plumelib.util.CollectionsPlume;

import java.util.List;

import javax.lang.model.element.AnnotationMirror;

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
        AnnotationMirror exprLTAnno =
                exprType.getEffectiveAnnotationInHierarchy(atypeFactory.LESS_THAN_UNKNOWN);
        if (exprLTAnno != null) {
            exprType.replaceAnnotation(normalizeExpressions(exprLTAnno));
        }
        AnnotationMirror castLTAnno =
                castType.getAnnotationInHierarchy(atypeFactory.LESS_THAN_UNKNOWN);
        if (castLTAnno != null) {
            castType.replaceAnnotation(normalizeExpressions(castLTAnno));
        }

        return super.isTypeCastSafe(castType, exprType);
    }

    /**
     * Returns the given annotation with its expressions in the format of {@link OffsetEquation}, so
     * that equal sums are equal strings. Does not change an expression that has no offset equation.
     *
     * @param lessThanAnno an annotation in the less than hierarchy
     * @return the annotation with its expressions in the format of {@link OffsetEquation}
     */
    private AnnotationMirror normalizeExpressions(AnnotationMirror lessThanAnno) {
        List<String> expressions = atypeFactory.getLessThanExpressions(lessThanAnno);
        if (expressions == null) {
            return lessThanAnno;
        }
        return atypeFactory.createLessThanQualifier(
                CollectionsPlume.mapList(
                        expression -> {
                            OffsetEquation equation =
                                    OffsetEquation.createOffsetFromJavaExpression(expression);
                            return equation.hasError() ? expression : equation.toString();
                        },
                        expressions));
    }
}
