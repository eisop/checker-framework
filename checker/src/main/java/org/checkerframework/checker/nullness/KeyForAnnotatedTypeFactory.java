package org.checkerframework.checker.nullness;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;
import org.checkerframework.checker.nullness.qual.PolyKeyFor;
import org.checkerframework.checker.nullness.qual.UnknownKeyFor;
import org.checkerframework.checker.signature.qual.CanonicalName;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGMethod;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.dataflow.expression.Unknown;
import org.checkerframework.dataflow.util.NodeUtils;
import org.checkerframework.framework.flow.CFAbstractAnalysis;
import org.checkerframework.framework.flow.CFAbstractAnalysis.FieldInitialValue;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.SubtypeIsSupersetQualifierHierarchy;
import org.checkerframework.framework.type.TypeVariableSubstitutor;
import org.checkerframework.framework.type.treeannotator.ListTreeAnnotator;
import org.checkerframework.framework.type.treeannotator.TreeAnnotator;
import org.checkerframework.framework.util.StringToJavaExpression;
import org.checkerframework.framework.util.dependenttypes.DependentTypesHelper;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.TreeUtils;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Parameterizable;
import javax.lang.model.element.TypeParameterElement;

/** The annotated type factory for the Key For Checker. */
public class KeyForAnnotatedTypeFactory
        extends GenericAnnotatedTypeFactory<
                KeyForValue, KeyForStore, KeyForTransfer, KeyForAnalysis> {

    /** The @{@link UnknownKeyFor} annotation. */
    protected final AnnotationMirror UNKNOWNKEYFOR =
            AnnotationBuilder.fromClass(elements, UnknownKeyFor.class);

    /** The @{@link KeyForBottom} annotation. */
    protected final AnnotationMirror KEYFORBOTTOM =
            AnnotationBuilder.fromClass(elements, KeyForBottom.class);

    /** The canonical name of the KeyFor class. */
    protected static final @CanonicalName String KEYFOR_NAME = KeyFor.class.getCanonicalName();

    /** The Map.containsKey method. */
    private final ExecutableElement mapContainsKey =
            TreeUtils.getMethod("java.util.Map", "containsKey", 1, processingEnv);

    /** The Map.get method. */
    private final ExecutableElement mapGet =
            TreeUtils.getMethod("java.util.Map", "get", 1, processingEnv);

    /** The Map.put method. */
    private final ExecutableElement mapPut =
            TreeUtils.getMethod("java.util.Map", "put", 2, processingEnv);

    /** The KeyFor.value field/element. */
    protected final ExecutableElement keyForValueElement =
            TreeUtils.getMethod(KeyFor.class, "value", 0, processingEnv);

    /** Moves annotations from one side of a pseudo-assignment to the other. */
    private final KeyForPropagator keyForPropagator = new KeyForPropagator(UNKNOWNKEYFOR);

    /**
     * If true, assume the argument to Map.get is always a key for the receiver map. This is set by
     * the `-AassumeKeyFor` command-line argument. However, if the Nullness Checker is being run,
     * then `-AassumeKeyFor` disables the Map Key Checker.
     */
    private final boolean assumeKeyFor;

    /** Decides whether the dataflow analysis of a method can refine any type. */
    private final KeyForFlowRefinementSources flowRefinementSources;

    /**
     * Creates a new KeyForAnnotatedTypeFactory.
     *
     * @param checker the associated checker
     */
    @SuppressWarnings("this-escape")
    public KeyForAnnotatedTypeFactory(BaseTypeChecker checker) {
        super(checker, true);

        assumeKeyFor = checker.hasOption("assumeKeyFor");
        flowRefinementSources = new KeyForFlowRefinementSources(this);

        // Add compatibility annotations:
        addAliasedTypeAnnotation(
                "org.checkerframework.checker.nullness.compatqual.KeyForDecl", KeyFor.class, true);
        addAliasedTypeAnnotation(
                "org.checkerframework.checker.nullness.compatqual.KeyForType", KeyFor.class, true);

        // While strictly required for soundness, this leads to too many false positives.  Printing
        // a key or putting it in a map erases all knowledge of what maps it was a key for.
        // TODO: Revisit when side effect annotations are more precise.
        // sideEffectsUnrefineAliases = true;

        this.postInit();
    }

    @Override
    protected boolean isFlowAnalysisRedundant(
            CFGMethod method, List<FieldInitialValue<KeyForValue>> fieldValues) {
        return flowRefinementSources.isFlowAnalysisRedundant(method, fieldValues)
                && !hasKeyForLowerBound(TreeUtils.elementFromDeclaration(method.getMethod()));
    }

    /**
     * Returns true if a type parameter of {@code method} or of a class or method that encloses it
     * has a lower bound other than {@code @UnknownKeyFor}, as {@code class C<@KeyForBottom T>} or
     * {@code class C<@KeyFor("m") T>}. A local variable whose type is such a type variable has the
     * lower bound of the type variable only through the dataflow analysis; without it, the local
     * variable has the default {@code @UnknownKeyFor}.
     *
     * @param method a method
     * @return true if a type parameter of {@code method} or of a class or method that encloses it
     *     has a lower bound other than {@code @UnknownKeyFor}
     */
    private boolean hasKeyForLowerBound(ExecutableElement method) {
        for (Element e = method; e != null; e = e.getEnclosingElement()) {
            if (!(e instanceof Parameterizable)) {
                continue;
            }
            for (TypeParameterElement typeParameter : ((Parameterizable) e).getTypeParameters()) {
                AnnotatedTypeVariable typeVariable =
                        (AnnotatedTypeVariable) getAnnotatedType(typeParameter);
                AnnotationMirror lowerBound =
                        typeVariable.getLowerBound().getAnnotationInHierarchy(UNKNOWNKEYFOR);
                if (lowerBound != null && !AnnotationUtils.areSame(lowerBound, UNKNOWNKEYFOR)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    protected Set<Class<? extends Annotation>> createSupportedTypeQualifiers() {
        return new LinkedHashSet<>(
                Arrays.asList(
                        KeyFor.class, UnknownKeyFor.class, KeyForBottom.class, PolyKeyFor.class));
    }

    @Override
    protected ParameterizedExecutableType constructorFromUse(
            NewClassTree tree, boolean inferTypeArgs) {
        ParameterizedExecutableType result = super.constructorFromUse(tree, inferTypeArgs);
        keyForPropagator.propagateNewClassTree(tree, result.executableType.getReturnType(), this);
        return result;
    }

    @Override
    protected TreeAnnotator createTreeAnnotator() {
        return new ListTreeAnnotator(
                super.createTreeAnnotator(),
                new KeyForPropagationTreeAnnotator(this, keyForPropagator));
    }

    @Override
    protected KeyForAnalysis createFlowAnalysis() {
        // Explicitly call the constructor instead of using reflection.
        return new KeyForAnalysis(checker, this);
    }

    @Override
    public KeyForTransfer createFlowTransferFunction(
            CFAbstractAnalysis<KeyForValue, KeyForStore, KeyForTransfer> analysis) {
        // Explicitly call the constructor instead of using reflection.
        return new KeyForTransfer((KeyForAnalysis) analysis);
    }

    /**
     * Given a string array 'values', returns an AnnotationMirror corresponding to @KeyFor(values)
     *
     * @param values the values for the {@code @KeyFor} annotation
     * @return a {@code @KeyFor} annotation with the given values
     */
    public AnnotationMirror createKeyForAnnotationMirrorWithValue(Set<String> values) {
        // Create an AnnotationBuilder with the ArrayList
        AnnotationBuilder builder = new AnnotationBuilder(getProcessingEnv(), KeyFor.class);
        builder.setValue("value", values.toArray());

        // Return the resulting AnnotationMirror
        return builder.build();
    }

    /**
     * Given a string 'value', returns an AnnotationMirror corresponding to @KeyFor(value)
     *
     * @param value the argument to {@code @KeyFor}
     * @return a {@code @KeyFor} annotation with the given value
     */
    public AnnotationMirror createKeyForAnnotationMirrorWithValue(String value) {
        return createKeyForAnnotationMirrorWithValue(Collections.singleton(value));
    }

    /**
     * Returns true if the expression tree is a key for the map.
     *
     * @param mapExpression expression that has type Map
     * @param tree expression that might be a key for the map
     * @return true if the expression is a key for the map
     */
    public boolean isKeyForMap(String mapExpression, ExpressionTree tree) {
        // This test only has an effect if the Map Key Checker is being run on its own.  If the
        // Nullness Checker is being run, then -AassumeKeyFor disables the Map Key Checker.
        if (assumeKeyFor) {
            return true;
        }
        Collection<String> maps = null;
        AnnotatedTypeMirror type = getAnnotatedType(tree);
        AnnotationMirror keyForAnno = type.getEffectiveAnnotation(KeyFor.class);
        if (keyForAnno != null) {
            maps =
                    AnnotationUtils.getElementValueArray(
                            keyForAnno, keyForValueElement, String.class);
        } else {
            KeyForValue value = getInferredValueFor(tree);
            if (value != null) {
                maps = value.getKeyForMaps();
            }
        }

        return maps != null && maps.contains(mapExpression);
    }

    @Override
    protected QualifierHierarchy createQualifierHierarchy() {
        return new SubtypeIsSupersetQualifierHierarchy(
                getSupportedTypeQualifiers(), processingEnv, KeyForAnnotatedTypeFactory.this);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A use that is written as {@code @UnknownKeyFor T} of a type variable whose lower bound is
     * {@code @UnknownKeyFor} is replaced by the type argument itself, so a value of that type is a
     * value of the type argument. Such a lower bound makes {@code @UnknownKeyFor T} a subtype of
     * {@code T} in the declaration, and it is not compared with a type argument (see {@link
     * KeyForVisitor}), so replacing the type argument's qualifier by {@code @UnknownKeyFor} would
     * let a method convert any value to a {@code @KeyFor} type argument.
     *
     * <p>For a type variable with another lower bound, as {@code <@KeyForBottom T>}, the
     * declaration cannot convert an {@code @UnknownKeyFor T} to a {@code T}, but it can convert a
     * value that is not a value of the type argument, such as a {@code @KeyFor("m") T}, to an
     * {@code @UnknownKeyFor T}. So such a use keeps its qualifier.
     */
    @Override
    protected TypeVariableSubstitutor createTypeVariableSubstitutor() {
        return new TypeVariableSubstitutor() {
            @Override
            protected AnnotatedTypeMirror substituteTypeVariable(
                    AnnotatedTypeMirror argument,
                    AnnotatedTypeVariable use,
                    boolean argumentIsInferred) {
                AnnotationMirror useAnno = use.getAnnotationInHierarchy(UNKNOWNKEYFOR);
                if (useAnno != null
                        && AnnotationUtils.areSame(useAnno, UNKNOWNKEYFOR)
                        && hasUnknownKeyForLowerBound(use)) {
                    return argument.deepCopy(true);
                }
                return super.substituteTypeVariable(argument, use, argumentIsInferred);
            }
        };
    }

    /**
     * Returns true if the lower bound of the type parameter that {@code use} is a use of is
     * {@code @UnknownKeyFor}, the default.
     *
     * @param use a use of a type variable
     * @return true if the declared lower bound of the type variable is {@code @UnknownKeyFor}
     */
    private boolean hasUnknownKeyForLowerBound(AnnotatedTypeVariable use) {
        // A primary annotation of the use replaces the qualifier of its bounds, so look at the
        // declaration.
        AnnotatedTypeVariable declaration =
                (AnnotatedTypeVariable) getAnnotatedType(use.getUnderlyingType().asElement());
        AnnotationMirror lowerBoundAnno =
                declaration.getLowerBound().getEffectiveAnnotationInHierarchy(UNKNOWNKEYFOR);
        return lowerBoundAnno != null && AnnotationUtils.areSame(lowerBoundAnno, UNKNOWNKEYFOR);
    }

    /**
     * Returns true if {@code tree} is an invocation of {@code Map.containsKey}.
     *
     * @param tree a tree
     * @return true if {@code tree} is an invocation of {@code Map.containsKey}
     */
    boolean isMapContainsKey(Tree tree) {
        return TreeUtils.isMethodInvocation(tree, mapContainsKey, getProcessingEnv());
    }

    /**
     * Returns true if {@code tree} is an invocation of {@code Map.get}.
     *
     * @param tree a tree
     * @return true if {@code tree} is an invocation of {@code Map.get}
     */
    boolean isMapGet(Tree tree) {
        return TreeUtils.isMethodInvocation(tree, mapGet, getProcessingEnv());
    }

    /**
     * Returns true if {@code tree} is an invocation of {@code Map.put}.
     *
     * @param tree a tree
     * @return true if {@code tree} is an invocation of {@code Map.put}
     */
    boolean isMapPut(Tree tree) {
        return TreeUtils.isMethodInvocation(tree, mapPut, getProcessingEnv());
    }

    /**
     * Returns true if {@code node} is an invocation of {@code Map.containsKey}.
     *
     * @param node a node
     * @return true if {@code node} is an invocation of {@code Map.containsKey}
     */
    boolean isMapContainsKey(Node node) {
        return NodeUtils.isMethodInvocation(node, mapContainsKey, getProcessingEnv());
    }

    /**
     * Returns true if {@code node} is an invocation of {@code Map.get}.
     *
     * @param node a node
     * @return true if {@code node} is an invocation of {@code Map.get}
     */
    boolean isMapGet(Node node) {
        return NodeUtils.isMethodInvocation(node, mapGet, getProcessingEnv());
    }

    /**
     * Returns true if {@code node} is an invocation of {@code Map.put}.
     *
     * @param node a node
     * @return true if {@code node} is an invocation of {@code Map.put}
     */
    boolean isMapPut(Node node) {
        return NodeUtils.isMethodInvocation(node, mapPut, getProcessingEnv());
    }

    /** Returns false. Redundancy in the KeyFor hierarchy is not worth warning about. */
    @Override
    public boolean shouldWarnIfStubRedundantWithBytecode() {
        return false;
    }

    @Override
    protected DependentTypesHelper createDependentTypesHelper() {
        return new KeyForDependentTypesHelper(this);
    }

    /**
     * Converts KeyFor annotations with an expression that the Dataflow Framework does not support,
     * such as a method reference, into {@code @UnknownKeyFor} in the type of method invocations.
     * This changes all such qualifiers on the type of a method invocation expression, even
     * qualifiers that are not primary annotations. This is unsound for qualifiers on type arguments
     * or array elements on modifiable objects. A KeyFor annotation with an expression that cannot
     * be expressed at the invocation is handled like in other type systems: only a primary
     * annotation is replaced.
     *
     * <p>For example, if the type of some method called, {@code getList(...)}, is changed from
     * {@code List<@KeyFor("a ? b : c") String>} to {@code List<@UnknownKeyFor String>}, then the
     * returned list may have @UnknownKeyFor strings added.
     *
     * <pre>{@code
     * List<String> l = getList(...);
     * l.add(randoString);
     * }</pre>
     *
     * This is probably ok for the KeyFor Checker because most of the collections of keys are
     * unmodifiable.
     */
    static class KeyForDependentTypesHelper extends DependentTypesHelper {

        /**
         * Creates a {@code KeyForDependentTypesHelper}.
         *
         * @param factory annotated type factory
         */
        public KeyForDependentTypesHelper(AnnotatedTypeFactory factory) {
            super(factory);
        }

        @Override
        public void atMethodInvocation(
                AnnotatedExecutableType methodType, MethodInvocationTree methodInvocationTree) {
            if (!hasDependentAnnotations()) {
                return;
            }
            ExecutableElement methodElt = TreeUtils.elementFromUse(methodInvocationTree);

            // The annotations on `declaredMethodType` will be copied to `methodType`.
            AnnotatedExecutableType declaredMethodType =
                    atypeFactory.getFrozenAnnotatedType(methodElt);
            if (!hasDependentType(declaredMethodType)) {
                return;
            }
            // convertAnnotatedTypeMirror modifies the type.
            declaredMethodType = declaredMethodType.deepCopy();

            StringToJavaExpression stringToJavaExpr;
            stringToJavaExpr =
                    stringExpr -> {
                        JavaExpression result =
                                StringToJavaExpression.atMethodInvocation(
                                        stringExpr,
                                        methodInvocationTree,
                                        atypeFactory.getChecker());
                        Unknown unknown = result.containedOfClass(Unknown.class);
                        if (unknown != null && !containsUnwritableUnknown(result)) {
                            throw JavaExpressionParseException.construct(
                                    result.toString(),
                                    "Expression " + unknown.toString() + " is unparsable.");
                        }
                        return result;
                    };

            convertAnnotatedTypeMirror(
                    writableAt(stringToJavaExpr, methodInvocationTree), declaredMethodType);
            copyViewpointAdaptedAnnotations(declaredMethodType, methodType, methodInvocationTree);
            replaceInexpressibleAnnotationsWithTop(methodType.getReturnType());
            this.errorAnnoReplacer.visit(methodType.getReturnType());
        }
    }
}
