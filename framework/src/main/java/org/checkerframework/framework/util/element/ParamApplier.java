package org.checkerframework.framework.util.element;

import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.tools.javac.code.Attribute;
import com.sun.tools.javac.code.Attribute.TypeCompound;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.TargetType;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.ElementAnnotationApplier;
import org.checkerframework.framework.util.element.ElementAnnotationUtil.UnexpectedAnnotationLocationException;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreeUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.VariableElement;

/** Adds annotations to one formal parameter of a method or lambda within a method. */
public class ParamApplier extends IndexedElementAnnotationApplier {

    /**
     * Apply annotations from {@code element} to {@code type}.
     *
     * @param type the type whose annotations to change
     * @param element where to get annotations from
     * @param atypeFactory the type factory
     * @throws UnexpectedAnnotationLocationException if there is trouble
     */
    public static void apply(
            AnnotatedTypeMirror type, VariableElement element, AnnotatedTypeFactory atypeFactory)
            throws UnexpectedAnnotationLocationException {
        new ParamApplier(type, element, atypeFactory).extractAndApply();
    }

    /**
     * Returns true if element represents a parameter.
     *
     * @param type ignored
     * @param element the element to test
     * @return if the element represents a parameter
     */
    public static boolean accepts(AnnotatedTypeMirror type, Element element) {
        return element.getKind() == ElementKind.PARAMETER;
    }

    /** The enclosing method. */
    private final Symbol.MethodSymbol enclosingMethod;

    /** Whether this is a parameter to a lambda expression. */
    private final boolean isLambdaParam;

    /** The index of the lambda parameter, or null if isLambdaParam is false. */
    private final @Nullable Integer lambdaParamIndex;

    /** The corresponding lambda expression tree, or null if isLambdaParam is false. */
    private final @Nullable LambdaExpressionTree lambdaTree;

    /** The type factory. */
    private final AnnotatedTypeFactory atypeFactory;

    /**
     * Constructor.
     *
     * @param type the type to annotate
     * @param element the corresponding element
     * @param atypeFactory the type factory
     */
    /*package-private*/ ParamApplier(
            AnnotatedTypeMirror type, VariableElement element, AnnotatedTypeFactory atypeFactory) {
        super(type, element);
        this.atypeFactory = atypeFactory;
        enclosingMethod = getParentMethod(element);

        if (enclosingMethod.getKind() != ElementKind.INSTANCE_INIT
                && enclosingMethod.getKind() != ElementKind.STATIC_INIT
                && enclosingMethod.getParameters().contains(element)) {
            lambdaTree = null;
            isLambdaParam = false;
            lambdaParamIndex = null;
        } else {
            Pair<VariableTree, LambdaExpressionTree> paramToEnclosingLambda =
                    ElementAnnotationApplier.getParamAndLambdaTree(element, atypeFactory);

            if (paramToEnclosingLambda != null) {
                VariableTree paramDecl = paramToEnclosingLambda.first;
                lambdaTree = paramToEnclosingLambda.second;
                isLambdaParam = true;
                lambdaParamIndex = lambdaTree.getParameters().indexOf(paramDecl);
            } else {
                lambdaTree = null;
                isLambdaParam = false;
                lambdaParamIndex = null;
            }
        }
    }

    /**
     * Returns the index of element its parent method's parameter list. Integer.MIN_VALUE if the
     * element is the receiver parameter.
     *
     * @return the index of element its parent method's parameter list. Integer.MIN_VALUE if the
     *     element is the receiver parameter
     */
    @Override
    public int getElementIndex() {
        if (isLambdaParam) {
            return lambdaParamIndex;
        }

        if (isReceiver(element)) {
            return Integer.MIN_VALUE;
        }

        int paramIndex = enclosingMethod.getParameters().indexOf(element);
        if (paramIndex == -1) {
            throw new BugInCF(
                    "Could not find parameter Element in parameter list. "
                            + "Parameter( "
                            + element
                            + " ) Parent ( "
                            + enclosingMethod
                            + " ) ");
        }

        return paramIndex;
    }

    /**
     * Returns the parameter index of anno's TypeAnnotationPosition.
     *
     * @return the parameter index of anno's TypeAnnotationPosition
     */
    @Override
    public int getTypeCompoundIndex(Attribute.TypeCompound anno) {
        return anno.getPosition().parameter_index;
    }

    /** The annotated targets. */
    private static final TargetType[] annotatedTargets =
            new TargetType[] {
                TargetType.METHOD_FORMAL_PARAMETER,
                TargetType.METHOD_RECEIVER,
                // Annotations on parameters to record constructors are marked as fields.
                TargetType.FIELD
            };

    /**
     * Returns {TargetType.METHOD_FORMAL_PARAMETER, TargetType.METHOD_RECEIVER}.
     *
     * @return {TargetType.METHOD_FORMAL_PARAMETER, TargetType.METHOD_RECEIVER}
     */
    @Override
    protected TargetType[] annotatedTargets() {
        return annotatedTargets;
    }

    /** The valid targets. */
    private static final TargetType[] validTargets =
            new TargetType[] {
                TargetType.METHOD_FORMAL_PARAMETER,
                TargetType.METHOD_RETURN,
                TargetType.THROWS,
                TargetType.METHOD_TYPE_PARAMETER,
                TargetType.METHOD_TYPE_PARAMETER_BOUND,
                TargetType.LOCAL_VARIABLE,
                TargetType.RESOURCE_VARIABLE,
                TargetType.EXCEPTION_PARAMETER,
                TargetType.NEW,
                TargetType.CAST,
                TargetType.INSTANCEOF,
                TargetType.METHOD_INVOCATION_TYPE_ARGUMENT,
                TargetType.CONSTRUCTOR_INVOCATION_TYPE_ARGUMENT,
                TargetType.METHOD_REFERENCE,
                TargetType.CONSTRUCTOR_REFERENCE,
                TargetType.METHOD_REFERENCE_TYPE_ARGUMENT,
                TargetType.CONSTRUCTOR_REFERENCE_TYPE_ARGUMENT,
                // TODO: from generic anonymous classes; remove when
                // we can depend on only seeing classfiles that were
                // generated by a javac that contains a fix for:
                // https://bugs.openjdk.org/browse/JDK-8198945
                TargetType.CLASS_EXTENDS,
                // TODO: javac gives an annotation on an array creation whose element type has
                // a wildcard type argument, such as new @NonNull List<?>[0], an UNKNOWN position.
                // Ignore until this javac bug is fixed:
                // https://bugs.openjdk.org/browse/JDK-8233945
                TargetType.UNKNOWN
            };

    /**
     * Returns any annotation TargetType that can be found on a method.
     *
     * @return any annotation TargetType that can be found on a method
     */
    @Override
    protected TargetType[] validTargets() {
        return validTargets;
    }

    /**
     * Returns the TypeCompounds (annotations) of the enclosing method for this parameter.
     *
     * @return the TypeCompounds (annotations) of the enclosing method for this parameter
     */
    @Override
    protected Iterable<Attribute.TypeCompound> getRawTypeAttributes() {
        return enclosingMethod.getRawTypeAttributes();
    }

    @Override
    protected Map<TargetClass, List<TypeCompound>> sift(
            Iterable<Attribute.TypeCompound> typeCompounds) {
        // this will sift out the annotations that do not have the right position index
        Map<TargetClass, List<Attribute.TypeCompound>> targetClassToAnnos =
                super.sift(typeCompounds);

        List<Attribute.TypeCompound> targeted = targetClassToAnnos.get(TargetClass.TARGETED);
        List<Attribute.TypeCompound> valid = targetClassToAnnos.get(TargetClass.VALID);

        // If this is a lambdaParam, filter out from targeted those annos that apply to method
        // formal parameters; if this is a method formal param, filter out from targeted those
        // annos that apply to lambdas. Single-pass compaction avoids O(n^2) ArrayList.remove(i).
        int writeIdx = 0;
        for (int i = 0, n = targeted.size(); i < n; ++i) {
            Attribute.TypeCompound tc = targeted.get(i);
            Tree onLambda = tc.position.onLambda;
            boolean keep;
            if (onLambda == null) {
                keep = !isLambdaParam;
            } else {
                keep = onLambda.equals(this.lambdaTree);
            }
            if (keep) {
                targeted.set(writeIdx++, tc);
            } else {
                valid.add(tc);
            }
        }
        if (writeIdx < targeted.size()) {
            targeted.subList(writeIdx, targeted.size()).clear();
        }

        return targetClassToAnnos;
    }

    /**
     * @param targeted type compounds with formal method parameter target types with parameter_index
     *     == getIndex
     */
    @Override
    protected void handleTargeted(List<TypeCompound> targeted)
            throws UnexpectedAnnotationLocationException {
        List<TypeCompound> formalParams = new ArrayList<>();
        Map<TargetType, List<TypeCompound>> targetToAnnos =
                ElementAnnotationUtil.partitionByTargetType(
                        targeted, formalParams, TargetType.METHOD_RECEIVER);

        if (isReceiver(element)) {
            ElementAnnotationUtil.annotateViaTypeAnnoPosition(
                    type, targetToAnnos.get(TargetType.METHOD_RECEIVER));
        } else if (formalParams.isEmpty() || !namesMemberClassThroughSubclass()) {
            ElementAnnotationUtil.annotateViaTypeAnnoPosition(type, formalParams);
        }
        // Otherwise, the positions of the annotations are within the written type, not within the
        // type of the parameter. The type of such a parameter is taken from its tree, see
        // TypeFromMemberVisitor.
    }

    /**
     * Returns true if the parameter is declared in source code with a type that names a member
     * class through a subclass of the class that declares it.
     *
     * @return true if the parameter is declared in source code with a type that names a member
     *     class through a subclass of the class that declares it
     * @see TreeUtils#namesMemberClassThroughSubclass
     */
    private boolean namesMemberClassThroughSubclass() {
        Tree decl = atypeFactory.declarationFromElement(element);
        return decl instanceof VariableTree
                && TreeUtils.namesMemberClassThroughSubclass(((VariableTree) decl).getType());
    }

    /**
     * Returns true if element represents the receiver parameter of a method.
     *
     * @param element an element
     * @return true if element represents the receiver parameter of a method
     */
    private boolean isReceiver(Element element) {
        return element.getKind() == ElementKind.PARAMETER
                && InternalUtils.isThisName(element.getSimpleName());
    }

    @Override
    protected boolean isAccepted() {
        return accepts(type, element);
    }

    /**
     * Returns the enclosing MethodSymbol of the given element, throwing an exception if the
     * symbol's enclosing element is not a MethodSymbol.
     *
     * @param methodChildElem some element that is a child of a method typeDeclaration (e.g. a
     *     parameter or return type)
     * @return the MethodSymbol of the method enclosing methodChildElem
     */
    public static Symbol.MethodSymbol getParentMethod(Element methodChildElem) {
        if (!(methodChildElem.getEnclosingElement() instanceof Symbol.MethodSymbol)) {
            throw new BugInCF(
                    "Element is not a direct child of a MethodSymbol. Element ( "
                            + methodChildElem
                            + " parent ( "
                            + methodChildElem.getEnclosingElement()
                            + " ) ");
        }
        return (Symbol.MethodSymbol) methodChildElem.getEnclosingElement();
    }

    @Override
    public void extractAndApply() throws UnexpectedAnnotationLocationException {
        ElementAnnotationUtil.addDeclarationAnnotationsFromElement(
                type, element.getAnnotationMirrors());
        super.extractAndApply();
    }
}
