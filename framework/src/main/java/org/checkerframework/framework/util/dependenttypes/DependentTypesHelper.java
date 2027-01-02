package org.checkerframework.framework.util.dependenttypes;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.LineMap;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.tools.javac.tree.JCTree;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.expression.FieldAccess;
import org.checkerframework.dataflow.expression.FormalParameter;
import org.checkerframework.dataflow.expression.InvocationActuals;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionConverter;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.dataflow.expression.JavaExpressionScanner;
import org.checkerframework.dataflow.expression.LocalVariable;
import org.checkerframework.dataflow.expression.MethodCall;
import org.checkerframework.dataflow.expression.OperandChanges;
import org.checkerframework.dataflow.expression.SuperReference;
import org.checkerframework.dataflow.expression.ThisReference;
import org.checkerframework.dataflow.expression.Unknown;
import org.checkerframework.framework.source.SourceChecker;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeParameterBounds;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.treeannotator.TreeAnnotator;
import org.checkerframework.framework.type.visitor.AnnotatedTypeScanner;
import org.checkerframework.framework.type.visitor.DoubleAnnotatedTypeScanner;
import org.checkerframework.framework.type.visitor.SimpleAnnotatedTypeScanner;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.StringToJavaExpression;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.BindingPatternUtils;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.DeconstructionPatternUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.checkerframework.javacutil.trees.DetachedVarSymbol;
import org.plumelib.util.CollectionsPlume;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Name;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/**
 * A class that helps checkers use qualifiers that are represented by annotations with Java
 * expression strings. This class performs the following main functions:
 *
 * <ol>
 *   <li>Converts the expression strings in an {@link AnnotationMirror} {@code am}, by creating a
 *       new annotation whose Java expression elements are the result of the conversion. See {@link
 *       #convertAnnotationMirror(StringToJavaExpression, AnnotationMirror)}, though clients do not
 *       call it (they call other methods in this class, which eventually call it). Subclasses can
 *       specialize this process by overriding methods in this class. Methods in this class always
 *       standardize Java expressions and may additionally viewpoint-adapt or delocalize
 *       expressions. Below is an explanation of each kind of conversion.
 *       <ul>
 *         <li>Standardization: the expressions in the annotations are converted such that two
 *             expression strings that are equivalent are made to be equal. For example, an instance
 *             field f may appear in an expression string as "f" or "this.f"; this class
 *             standardizes both strings to "this.f". All dependent type annotations must be
 *             standardized so that the implementation of {@link
 *             org.checkerframework.framework.type.QualifierHierarchy#isSubtypeShallow(AnnotationMirror,
 *             TypeMirror, AnnotationMirror, TypeMirror)} can assume that two expressions are
 *             equivalent if their string representations are {@code equals()}.
 *         <li>Viewpoint-adaption: converts an expression to some use site. For example, in method
 *             bodies, formal parameter references such as "#2" are converted to the name of the
 *             formal parameter. Another example, is at method call site, "this" is converted to the
 *             receiver of the method invocation.
 *         <li>Delocalization: removes all expressions with references to local variables that are
 *             not parameters and changes parameters to the "#1" syntax.
 *       </ul>
 *   <li>If any of the conversions above results in an invalid expression, this class changes
 *       invalid expression strings to an error string that includes the reason why the expression
 *       is invalid. For example, {@code @KeyFor("m")} would be changed to {@code @KeyFor("[error
 *       for expression: m error: m: identifier not found]")} if m is not a valid identifier. This
 *       allows subtyping checks to assume that if two strings are equal and not errors, they
 *       reference the same valid Java expression.
 *   <li>Checks annotated types for error strings that have been added by this class and issues an
 *       error if any are found.
 * </ol>
 *
 * <p>Steps 2 and 3 are separated so that an error is issued only once per invalid expression string
 * rather than every time the expression string is parsed. (The expression string is parsed multiple
 * times because annotated types are created multiple times.)
 */
public class DependentTypesHelper {

    /** AnnotatedTypeFactory */
    protected final AnnotatedTypeFactory atypeFactory;

    /**
     * Maps from an annotation name, the fully-qualified name of its class, to its elements that are
     * Java expressions.
     */
    private final Map<String, List<ExecutableElement>> annoToElements;

    /** This scans an annotated type and returns a list of {@link DependentTypesError}. */
    private final ExpressionErrorCollector expressionErrorCollector =
            new ExpressionErrorCollector();

    /** Returns true if a type contains a type variable. */
    private final SimpleAnnotatedTypeScanner<Boolean, Void> typeVariableFinder =
            new SimpleAnnotatedTypeScanner<>(
                    (type, p) -> type.getKind() == TypeKind.TYPEVAR, Boolean::logicalOr, false);

    /**
     * The error of an expression that, after viewpoint adaptation, contains an {@link Unknown} that
     * was not created from an expression: the expression cannot be expressed where the annotated
     * member is used. The string "?" of such an {@link Unknown} does not denote it, and the strings
     * of two different ones are equal, so the expression is not written into the annotation.
     */
    private static final String CANNOT_BE_EXPRESSED = "cannot be expressed here";

    /**
     * The error of an expression that mentions the receiver or an argument of an invocation, if
     * evaluating another argument can change its value. This is not reported as an invalid
     * expression. Instead, the error that an argument has the wrong type, or that a contract is not
     * satisfied, shows this string. In a type, the result of {@link #locationOf} is appended to it.
     */
    private static final String CHANGED_OPERAND =
            "evaluating another argument can change its value";

    /**
     * True if this has created an error {@link #CANNOT_BE_EXPRESSED}. Until then, there is nothing
     * to report.
     */
    private boolean createdInexpressibleError = false;

    /**
     * This scans the annotated type and replaces any dependent type annotation that has a parse
     * error, other than an expression that cannot be expressed here, with the top annotation in the
     * hierarchy.
     */
    protected final ErrorAnnoReplacer errorAnnoReplacer;

    /**
     * A scanner that applies a function to each {@link AnnotationMirror} and replaces it in the
     * given {@code AnnotatedTypeMirror}. (This side-effects the {@code AnnotatedTypeMirror}.)
     */
    private final AnnotatedTypeReplacer annotatedTypeReplacer = new AnnotatedTypeReplacer();

    /**
     * Copies annotations that might have been viewpoint adapted from the visited type (the first
     * formal parameter of {@code ViewpointAdaptedCopier#visit}) to the second formal parameter.
     */
    protected final ViewpointAdaptedCopier viewpointAdaptedCopier = new ViewpointAdaptedCopier();

    /** The type mirror for java.lang.Object. */
    protected final TypeMirror objectTM;

    /**
     * Snapshot of {@link #annoToElements}'s key set, used by {@link ViewpointAdaptedCopier#scan} to
     * iterate dependent annotation names without allocating a fresh {@code keySet} iterator at
     * every visited type node. Initialized in the constructor after {@link #annoToElements} is
     * fully populated. Empty (length 0) when there are no dependent annotations.
     */
    private final String[] dependentAnnoNames;

    /**
     * Creates a {@code DependentTypesHelper}.
     *
     * @param atypeFactory annotated type factory
     */
    public DependentTypesHelper(AnnotatedTypeFactory atypeFactory) {
        this.atypeFactory = atypeFactory;
        this.errorAnnoReplacer = new ErrorAnnoReplacer();
        this.annoToElements = new HashMap<>();
        for (Class<? extends Annotation> expressionAnno :
                atypeFactory.getSupportedTypeQualifiers()) {
            List<ExecutableElement> elementList =
                    getExpressionElements(expressionAnno, atypeFactory.getProcessingEnv());
            if (!elementList.isEmpty()) {
                annoToElements.put(expressionAnno.getCanonicalName(), elementList);
            }
        }
        this.dependentAnnoNames = annoToElements.keySet().toArray(new String[0]);

        this.objectTM =
                TypesUtils.typeFromClass(
                        Object.class, atypeFactory.types, atypeFactory.getElementUtils());
    }

    /**
     * Returns true if any qualifier in the type system is a dependent type annotation.
     *
     * @return true if any qualifier in the type system is a dependent type annotation
     */
    public boolean hasDependentAnnotations() {
        return !annoToElements.isEmpty();
    }

    /**
     * Returns a list of the elements in the annotation class that should be interpreted as Java
     * expressions, namely those annotated with {@code @}{@link JavaExpression}.
     *
     * @param clazz annotation class
     * @param env processing environment for getting the ExecutableElement
     * @return a list of the elements in the annotation class that should be interpreted as Java
     *     expressions
     */
    private static List<ExecutableElement> getExpressionElements(
            Class<? extends Annotation> clazz, ProcessingEnvironment env) {
        Method[] methods = clazz.getMethods();
        if (methods == null) {
            return Collections.emptyList();
        }
        List<ExecutableElement> elements = new ArrayList<>();
        for (Method method : methods) {
            org.checkerframework.framework.qual.JavaExpression javaExpressionAnno =
                    method.getAnnotation(org.checkerframework.framework.qual.JavaExpression.class);
            if (javaExpressionAnno != null) {
                elements.add(
                        TreeUtils.getMethod(
                                clazz, method.getName(), method.getParameterCount(), env));
            }
        }
        return elements;
    }

    /**
     * Returns the elements of the annotation that are Java expressions.
     *
     * @param am an annotation
     * @return the elements of the annotation that are Java expressions
     */
    private List<ExecutableElement> getListOfExpressionElements(AnnotationMirror am) {
        return annoToElements.getOrDefault(
                AnnotationUtils.annotationName(am), Collections.emptyList());
    }

    /**
     * Creates a TreeAnnotator that viewpoint-adapts dependent type annotations.
     *
     * @return a new TreeAnnotator that viewpoint-adapts dependent type annotations
     */
    public TreeAnnotator createDependentTypesTreeAnnotator() {
        assert hasDependentAnnotations();
        return new DependentTypesTreeAnnotator(atypeFactory, this);
    }

    //
    // Methods that convert annotations
    //

    /** If true, log information about where lambdas are created. */
    // This variable is only set here; edit the source code to modify it.
    private static final boolean debugStringToJavaExpression = false;

    /**
     * Viewpoint-adapts the dependent type annotations on the bounds of the type parameters of the
     * declaration of {@code typeUse} to {@code typeUse}.
     *
     * @param bounds annotated types of the bounds of the type parameters; its elements are
     *     side-effected by this method (but the list itself is not side-effected)
     * @param typeUse a use of a type with type parameter bounds {@code bounds}
     */
    public void atParameterizedTypeUse(
            List<AnnotatedTypeParameterBounds> bounds, TypeElement typeUse) {
        if (!hasDependentAnnotations()) {
            return;
        }

        StringToJavaExpression stringToJavaExpr =
                stringExpr ->
                        StringToJavaExpression.atTypeDecl(
                                stringExpr, typeUse, atypeFactory.getChecker());
        if (debugStringToJavaExpression) {
            System.out.printf(
                    "atParameterizedTypeUse(%s, %s) created %s%n",
                    bounds, typeUse, stringToJavaExpr);
        }
        for (AnnotatedTypeParameterBounds bound : bounds) {
            convertAnnotatedTypeMirror(stringToJavaExpr, bound.getUpperBound());
            convertAnnotatedTypeMirror(stringToJavaExpr, bound.getLowerBound());
        }
    }

    /**
     * Viewpoint-adapts the dependent type annotations in the methodType to the
     * methodInvocationTree.
     *
     * <p>{@code methodType} has been viewpoint-adapted to the call site, except for any dependent
     * type annotations. This method viewpoint-adapts the dependent type annotations.
     *
     * @param methodType type of the method invocation; is side-effected by this method
     * @param methodInvocationTree use of the method
     */
    public void atMethodInvocation(
            AnnotatedExecutableType methodType, MethodInvocationTree methodInvocationTree) {
        if (!hasDependentAnnotations()) {
            return;
        }
        atInvocation(methodType, methodInvocationTree);
    }

    /**
     * Viewpoint-adapts the dependent type annotations in the constructorType to the newClassTree.
     *
     * <p>{@code constructorType} has been viewpoint-adapted to the call site, except for any
     * dependent type annotations. This method viewpoint-adapts the dependent type annotations.
     *
     * @param constructorType type of the constructor invocation; is side-effected by this method
     * @param newClassTree invocation of the constructor
     */
    public void atConstructorInvocation(
            AnnotatedExecutableType constructorType, NewClassTree newClassTree) {
        if (!hasDependentAnnotations()) {
            return;
        }
        atInvocation(constructorType, newClassTree);
    }

    /**
     * Viewpoint-adapts dependent type annotations in a method or constructor type.
     *
     * <p>{@code methodType} has been viewpoint-adapted to the call site, except for any dependent
     * type annotations. (For example, type variables have been substituted and polymorphic
     * qualifiers have been resolved.) This method viewpoint-adapts the dependent type annotations.
     *
     * @param methodType type of the method or constructor invocation; is side-effected by this
     *     method
     * @param tree invocation of the method or constructor
     */
    private void atInvocation(AnnotatedExecutableType methodType, ExpressionTree tree) {
        assert hasDependentAnnotations();
        Element methodElt = TreeUtils.elementFromUse(tree);
        // Because methodType is the type post type variable substitution, it has annotations from
        // both the method declaration and the type arguments at the use of the method. Annotations
        // from type arguments must not be viewpoint-adapted to the call site. For example:
        //   Map<String, String> map = ...;
        //   List<@KeyFor("this.map") String> list = ...;
        //   list.get(0)
        //
        // methodType is @KeyFor("this.map") String get(int)
        // "this.map" must not be viewpoint-adapted to the invocation because it is not from
        // the method declaration, but added during type variable substitution.
        //
        // So this implementation gets the declared type of the method, declaredMethodType,
        // viewpoint-adapts all dependent type annotations in declaredMethodType to the call site,
        // and then copies the viewpoint-adapted annotations from methodType except for types that
        // are replaced by type variable substitution. (Those annotations are viewpoint-adapted
        // before type variable substitution.)

        // The annotations on `declaredMethodType` will be copied to `methodType`.
        AnnotatedExecutableType declaredMethodType =
                (AnnotatedExecutableType) atypeFactory.getFrozenAnnotatedType(methodElt);
        if (!hasDependentType(declaredMethodType)) {
            return;
        }
        // convertAnnotatedTypeMirror modifies the type.
        declaredMethodType = declaredMethodType.deepCopy();

        InvocationActuals actuals =
                StringToJavaExpression.invocationActuals(tree, atypeFactory.getChecker());
        if (debugStringToJavaExpression) {
            System.out.printf(
                    "atInvocation(%s, %s)%n", methodType, TreeUtils.toStringTruncated(tree, 65));
        }
        adaptInvocationType(
                declaredMethodType,
                methodType,
                tree,
                actuals,
                time ->
                        stringExpr ->
                                StringToJavaExpression.atInvocation(
                                        stringExpr,
                                        tree,
                                        actuals,
                                        time,
                                        atypeFactory.getChecker()));
        // The result guarantees nothing about an expression that cannot be expressed here.  Any
        // other annotation with such an expression, of a parameter or a type argument of the
        // result, can be a requirement; checkMethodInvocationForInexpressibleExpressions reports it
        // for a method invocation.  The result of a constructor keeps the annotation, so that an
        // annotation that is written in the class instance creation is compared with it.
        if (tree instanceof MethodInvocationTree) {
            replaceInexpressibleAnnotationsWithTop(methodType.getReturnType());
        }
    }

    /**
     * Viewpoint-adapts the dependent type annotations in the declared type of a method or
     * constructor to an invocation, and copies them to the type of the invocation.
     *
     * <p>The type of an argument is about the values of expressions right after that argument is
     * evaluated, but an annotation on its parameter is about the values that are passed. So each
     * parameter type is adapted for the time at which its argument has been evaluated, and the
     * return type for the time after the method has been executed. If variable-arity arguments are
     * passed separately, each of them is treated like this, and the type of the array is adapted
     * for the time right before the method is executed.
     *
     * @param declaredMethodType the declared type; is side-effected by this method
     * @param methodType the type of the invocation; is side-effected by this method
     * @param tree invocation of the method or constructor
     * @param actuals the actual receiver and arguments of {@code tree}
     * @param stringToJavaExpr maps a time, as defined by {@link InvocationActuals}, to the function
     *     that converts an expression for a use at that time
     */
    protected final void adaptInvocationType(
            AnnotatedExecutableType declaredMethodType,
            AnnotatedExecutableType methodType,
            ExpressionTree tree,
            InvocationActuals actuals,
            IntFunction<StringToJavaExpression> stringToJavaExpr) {
        int beforeInvocation = actuals.timeBeforeInvocation();
        if (!actuals.dependsOnTime()) {
            convertAnnotatedTypeMirror(
                    writableAt(stringToJavaExpr.apply(beforeInvocation), tree), declaredMethodType);
            copyViewpointAdaptedAnnotations(declaredMethodType, methodType, tree);
            return;
        }

        if (declaredMethodType.getReceiverType() != null) {
            convertAnnotatedTypeMirror(
                    writableAt(stringToJavaExpr.apply(0), tree),
                    declaredMethodType.getReceiverType());
        }
        List<AnnotatedTypeMirror> declaredParams = declaredMethodType.getParameterTypes();
        List<AnnotatedTypeMirror> params = methodType.getParameterTypes();
        int varargsIndex = declaredParams.size() - 1;
        AnnotatedTypeMirror varargsComponent =
                hasExpandedVarargs(declaredParams, params, methodType.getVarargType(), tree)
                        ? ((AnnotatedArrayType) declaredParams.get(varargsIndex))
                                .getComponentType()
                                .deepCopy()
                        : null;
        for (int i = 0; i < declaredParams.size(); i++) {
            // The array of expanded varargs is created after all arguments have been evaluated.
            int time = varargsComponent != null && i == varargsIndex ? beforeInvocation : i + 1;
            convertAnnotatedTypeMirror(
                    writableAt(stringToJavaExpr.apply(time), tree), declaredParams.get(i));
        }
        StringToJavaExpression afterInvocation =
                writableAt(stringToJavaExpr.apply(actuals.timeAfterInvocation()), tree);
        convertAnnotatedTypeMirror(afterInvocation, declaredMethodType.getReturnType());
        for (AnnotatedTypeMirror thrownType : declaredMethodType.getThrownTypes()) {
            convertAnnotatedTypeMirror(afterInvocation, thrownType);
        }
        for (AnnotatedTypeMirror typeVariable : declaredMethodType.getTypeVariables()) {
            convertAnnotatedTypeMirror(afterInvocation, typeVariable);
        }

        if (varargsComponent == null) {
            viewpointAdaptedCopier.visit(declaredMethodType, methodType);
        } else {
            copyAllButExpandedVarargs(declaredMethodType, methodType);
            AnnotatedTypeMirror component = null;
            for (int i = varargsIndex; i < params.size(); i++) {
                if (component == null || actuals.argumentHasSideEffect(i + 1)) {
                    component = varargsComponent.deepCopy();
                    convertAnnotatedTypeMirror(
                            writableAt(stringToJavaExpr.apply(i + 1), tree), component);
                }
                viewpointAdaptedCopier.visit(component, params.get(i));
            }
        }
    }

    /**
     * Copies the viewpoint-adapted dependent type annotations of {@code declaredMethodType} to
     * {@code methodType}, using {@link #viewpointAdaptedCopier}.
     *
     * <p>At a varargs invocation, {@link AnnotatedTypes#adaptParameters} may have replaced the
     * varargs array parameter of {@code methodType} by one copy of its component type per varargs
     * argument. Those parameters no longer line up with the parameters of {@code
     * declaredMethodType}, so this method copies the annotations of the declared varargs component
     * type to each of them, and the annotations of the declared varargs parameter to the vararg
     * type of {@code methodType}, but not to the first expanded parameter.
     *
     * @param declaredMethodType the declared method type, whose dependent type annotations have
     *     been viewpoint-adapted to the invocation
     * @param methodType type of the method or constructor invocation; is side-effected by this
     *     method
     * @param tree invocation of the method or constructor
     */
    protected final void copyViewpointAdaptedAnnotations(
            AnnotatedExecutableType declaredMethodType,
            AnnotatedExecutableType methodType,
            ExpressionTree tree) {
        List<AnnotatedTypeMirror> declaredParams = declaredMethodType.getParameterTypes();
        List<AnnotatedTypeMirror> params = methodType.getParameterTypes();
        if (!hasExpandedVarargs(declaredParams, params, methodType.getVarargType(), tree)) {
            viewpointAdaptedCopier.visit(declaredMethodType, methodType);
            return;
        }
        copyAllButExpandedVarargs(declaredMethodType, methodType);
        int varargsIndex = declaredParams.size() - 1;
        AnnotatedTypeMirror declaredComponentType =
                ((AnnotatedArrayType) declaredParams.get(varargsIndex)).getComponentType();
        for (int i = varargsIndex; i < params.size(); i++) {
            viewpointAdaptedCopier.visit(declaredComponentType, params.get(i));
        }
    }

    /**
     * Copies the viewpoint-adapted dependent type annotations of {@code declaredMethodType} to
     * {@code methodType}, whose varargs parameter has been expanded, except for those of the
     * expanded parameters. The annotations of the declared varargs array are copied to the vararg
     * type of {@code methodType}.
     *
     * @param declaredMethodType the declared method type, whose dependent type annotations have
     *     been viewpoint-adapted to the invocation
     * @param methodType type of the method or constructor invocation; is side-effected by this
     *     method
     */
    private void copyAllButExpandedVarargs(
            AnnotatedExecutableType declaredMethodType, AnnotatedExecutableType methodType) {
        List<AnnotatedTypeMirror> declaredParams = declaredMethodType.getParameterTypes();
        List<AnnotatedTypeMirror> params = methodType.getParameterTypes();
        int varargsIndex = declaredParams.size() - 1;
        // Visiting the method types pairs the declared varargs array with the first expanded
        // parameter, and copies the annotations of the array to it. Undo that.
        AnnotatedTypeMirror firstExpanded =
                varargsIndex < params.size() ? params.get(varargsIndex).deepCopy() : null;
        viewpointAdaptedCopier.visit(declaredMethodType, methodType);
        if (firstExpanded != null) {
            new org.checkerframework.framework.type.AnnotatedTypeReplacer()
                    .visit(firstExpanded, params.get(varargsIndex));
        }
        viewpointAdaptedCopier.visit(declaredParams.get(varargsIndex), methodType.getVarargType());
    }

    /**
     * Returns true if {@code tree} is a varargs invocation at which {@link
     * AnnotatedTypes#adaptParameters} replaced the varargs array parameter by one copy of its
     * component type per varargs argument.
     *
     * @param declaredParams the parameter types of the declared method type
     * @param params the parameter types of the type of the invocation
     * @param varargType the vararg type of the type of the invocation, or null
     * @param tree invocation of the method or constructor
     * @return true if the varargs parameter has been expanded
     */
    private static boolean hasExpandedVarargs(
            List<AnnotatedTypeMirror> declaredParams,
            List<AnnotatedTypeMirror> params,
            @Nullable AnnotatedArrayType varargType,
            ExpressionTree tree) {
        int numDeclaredParams = declaredParams.size();
        if (varargType == null
                || !TreeUtils.isVarargsCall(tree)
                || numDeclaredParams == 0
                || declaredParams.get(numDeclaredParams - 1).getKind() != TypeKind.ARRAY) {
            // Not a varargs call, or a signature polymorphic method, whose declared parameter
            // types are those of the arguments.
            return false;
        }
        if (params.size() != numDeclaredParams) {
            return true;
        }
        // An expanded parameter is the component type, which has a smaller array depth than the
        // varargs array.
        AnnotatedTypeMirror lastParam = params.get(numDeclaredParams - 1);
        return lastParam.getKind() != TypeKind.ARRAY
                || AnnotatedTypes.getArrayDepth((AnnotatedArrayType) lastParam)
                        != AnnotatedTypes.getArrayDepth(varargType);
    }

    /**
     * Viewpoint-adapts the Java expressions in annotations written on a field declaration to the
     * use at {@code fieldAccess}.
     *
     * @param type its type; is side-effected by this method
     * @param fieldAccess a field access
     */
    public void atFieldAccess(AnnotatedTypeMirror type, MemberSelectTree fieldAccess) {
        if (!hasDependentType(type)) {
            return;
        }

        StringToJavaExpression stringToJavaExpr =
                stringExpr ->
                        StringToJavaExpression.atFieldAccess(
                                stringExpr, fieldAccess, atypeFactory.getChecker());
        if (debugStringToJavaExpression) {
            System.out.printf(
                    "atFieldAccess(%s, %s) created %s%n",
                    type, TreeUtils.toStringTruncated(fieldAccess, 65), stringToJavaExpr);
        }
        convertAnnotatedTypeMirror(writableAt(stringToJavaExpr, fieldAccess), type);
    }

    /**
     * Viewpoint-adapts the Java expressions in annotations written on a record component to a
     * record pattern: a component is replaced by the pattern variable that the pattern binds to it.
     * For {@code record R(Map<String, String> map, @KeyFor("map") String key)}, the type of the
     * component {@code key} at the pattern {@code R(var m, var k)} is {@code @KeyFor("m") String}.
     *
     * <p>{@code type} is the type after type variable substitution. As in {@link #atInvocation}, an
     * annotation from a type argument of the record type is not viewpoint-adapted: it already
     * refers to the context of the pattern. For {@code record P<T>(Map<String, String> map, T t)}
     * and a value of type {@code P<@KeyFor("this.map") String>}, the type of the component {@code
     * t} keeps {@code @KeyFor("this.map")}.
     *
     * <p>An annotation that contains any other expression that depends on the record cannot be
     * expressed, because there is no expression for the record. In particular, that is the case if
     * the pattern does not bind a variable to the component, or if the variable is reassigned. A
     * primary annotation that cannot be expressed is replaced with the top qualifier.
     *
     * @param type the type of a component of the record, as a member of the type of the record
     *     pattern; is side-effected by this method
     * @param accessor the accessor of that component
     * @param recordPatternPath the path to the record pattern
     */
    public void atRecordPattern(
            AnnotatedTypeMirror type, ExecutableElement accessor, TreePath recordPatternPath) {
        if (!hasDependentAnnotations()) {
            return;
        }
        // Only the annotations on the declared type are viewpoint-adapted, and then copied to type.
        AnnotatedTypeMirror declaredType =
                atypeFactory.getFrozenAnnotatedType(accessor).getReturnType();
        if (!hasDependentType(declaredType)) {
            return;
        }
        // convertAnnotatedTypeMirror modifies the type.
        declaredType = declaredType.deepCopy();

        TypeElement recordElt = ElementUtils.enclosingTypeElement(accessor);
        JavaExpressionConverter toPatternVariables =
                new JavaExpressionConverter() {
                    @Override
                    protected JavaExpression visitFieldAccess(
                            FieldAccess fieldAccess, Void unused) {
                        VariableElement variable =
                                fieldAccess.getReceiver() instanceof ThisReference
                                        ? componentVariable(
                                                fieldAccess.getField(),
                                                recordElt,
                                                recordPatternPath.getLeaf())
                                        : null;
                        return variable != null
                                ? new LocalVariable(variable)
                                : super.visitFieldAccess(fieldAccess, unused);
                    }

                    @Override
                    protected JavaExpression visitMethodCall(MethodCall methodCall, Void unused) {
                        VariableElement variable =
                                methodCall.getReceiver() instanceof ThisReference
                                                && methodCall.getArguments().isEmpty()
                                        ? componentVariable(
                                                methodCall.getElement(),
                                                recordElt,
                                                recordPatternPath.getLeaf())
                                        : null;
                        return variable != null
                                ? new LocalVariable(variable)
                                : super.visitMethodCall(methodCall, unused);
                    }

                    @Override
                    protected JavaExpression visitThisReference(
                            ThisReference thisReference, Void unused) {
                        return new Unknown(thisReference.getType());
                    }
                };
        convertAnnotatedTypeMirror(
                writableAt(
                        stringExpr ->
                                toPatternVariables.convert(
                                        StringToJavaExpression.atMethodDecl(
                                                stringExpr, accessor, atypeFactory.getChecker())),
                        recordPatternPath.getLeaf()),
                declaredType);
        viewpointAdaptedCopier.visit(declaredType, type);
        replaceInexpressibleAnnotationsWithTop(type);
    }

    /**
     * Returns the variable that a record pattern binds to the record component whose field or
     * accessor is {@code member}. Returns null if {@code member} is not a field or an accessor of a
     * component, if the pattern does not bind a variable to the component, or if the variable does
     * not always have the value of the component, because it is reassigned or because the record
     * declares the accessor, from which the variable gets its value, explicitly. A class file does
     * not tell whether an accessor is declared explicitly, so the result is also null for a record
     * from a class file.
     *
     * @param member a field or a method
     * @param recordElt a record
     * @param recordPattern a record pattern for {@code recordElt}
     * @return the variable that is bound to the component of {@code member}, or null
     */
    private static @Nullable VariableElement componentVariable(
            Element member, TypeElement recordElt, Tree recordPattern) {
        if (!recordElt.equals(member.getEnclosingElement()) || ElementUtils.isStatic(member)) {
            return null;
        }
        Name name = member.getSimpleName();
        ExecutableElement accessor = ElementUtils.getRecordAccessor(recordElt, name);
        if (accessor == null || !ElementUtils.isAutoGeneratedRecordMember(accessor)) {
            return null;
        }
        List<? extends Element> components = ElementUtils.getRecordComponents(recordElt);
        List<? extends Tree> nestedPatterns =
                DeconstructionPatternUtils.getNestedPatterns(recordPattern);
        for (int i = 0; i < components.size(); i++) {
            if (components.get(i).getSimpleName() == name) {
                Tree nestedPattern = nestedPatterns.get(i);
                if (!TreeUtils.isBindingPatternTree(nestedPattern)) {
                    return null;
                }
                VariableElement variable =
                        TreeUtils.elementFromDeclaration(
                                BindingPatternUtils.getVariable(nestedPattern));
                return variable != null
                                && variable.getSimpleName().length() != 0
                                && ElementUtils.isEffectivelyFinal(variable)
                        ? variable
                        : null;
            }
        }
        return null;
    }

    /**
     * Viewpoint-adapts the Java expressions in annotations written on the signature of the method
     * declaration (for example, a return type) to the body of the method. This means the parameter
     * syntax, e.g. "#2", is converted to the names of the parameter.
     *
     * @param atm a type at the method signature; is side-effected by this method
     * @param methodDeclTree a method declaration
     */
    public void atMethodBody(AnnotatedTypeMirror atm, MethodTree methodDeclTree) {
        if (!hasDependentType(atm)) {
            return;
        }

        StringToJavaExpression stringToJavaExpr =
                stringExpr ->
                        StringToJavaExpression.atMethodBody(
                                stringExpr, methodDeclTree, atypeFactory.getChecker());
        if (debugStringToJavaExpression) {
            System.out.printf(
                    "atMethodBody(%s, %s) 1 created %s%n",
                    atm, TreeUtils.toStringTruncated(methodDeclTree, 65), stringToJavaExpr);
        }
        convertAnnotatedTypeMirror(stringToJavaExpr, atm);
    }

    /**
     * Standardizes the Java expressions in annotations to a type declaration.
     *
     * @param type the type of the type declaration; is side-effected by this method
     * @param typeElt the element of the type declaration
     */
    public void atTypeDecl(AnnotatedTypeMirror type, TypeElement typeElt) {
        if (!hasDependentType(type)) {
            return;
        }

        StringToJavaExpression stringToJavaExpr =
                stringExpr ->
                        StringToJavaExpression.atTypeDecl(
                                stringExpr, typeElt, atypeFactory.getChecker());
        if (debugStringToJavaExpression) {
            System.out.printf("atTypeDecl(%s, %s) created %s%n", type, typeElt, stringToJavaExpr);
        }
        convertAnnotatedTypeMirror(stringToJavaExpr, type);
    }

    /** A set containing {@link Tree.Kind#METHOD} and {@link Tree.Kind#LAMBDA_EXPRESSION}. */
    private static final Set<Tree.Kind> METHOD_OR_LAMBDA =
            EnumSet.of(Tree.Kind.METHOD, Tree.Kind.LAMBDA_EXPRESSION);

    /**
     * Standardize the Java expressions in annotations in a variable declaration. Converts the
     * parameter syntax, e.g "#1", to the parameter name. For an unqualified use of an instance
     * field, also viewpoint-adapts them to the implicit receiver.
     *
     * @param type the type of the variable declaration; is side-effected by this method
     * @param declarationTree the variable declaration, or an identifier that is a use of a field
     * @param variableElt the element of the variable declaration
     */
    public void atVariableDeclaration(
            AnnotatedTypeMirror type, Tree declarationTree, VariableElement variableElt) {
        if (!hasDependentType(type)) {
            return;
        }

        TreePath pathToVariableDecl = atypeFactory.getPath(declarationTree);
        assert pathToVariableDecl != null;

        if (variableElt instanceof DetachedVarSymbol) {
            // Skip standardizing the Java expression in annotations of artificial variables,
            // because artificial variables are created and initialized with standardized Java
            // expressions.
            // For example, for the following code fragment from
            //   Nullness test case checker/tests/nullness-asserts/NonNullMapValue.java
            //
            //    ...
            //    static HashMap<Integer, Date> call_hashmap = new HashMap<>();
            //
            //    public foo() {
            //        for (Integer i : call_hashmap.keySet()) {
            //            @NonNull Date d = call_hashmap.get(i);
            //        }
            //    }
            //    ...
            //
            //
            // the CFGBuilder creates the initialized artificial iterator as follows:
            //      iter#num0 = NonNullMapValue.call_hashmap.keySet().iterator()
            // Therefore, for the Map Key Checker, the type of the variable "i" is
            // @KeyFor({"NonNullMapValue.call_hashmap"}), the string in which is already
            // standardized.
            return;
        }
        ElementKind variableKind = variableElt.getKind();
        if (ElementUtils.isBindingVariable(variableElt)) {
            if (declarationTree instanceof VariableTree
                    && (((VariableTree) declarationTree).getType() == null
                            || TreeUtils.isVariableTreeDeclaredUsingVar(
                                    (VariableTree) declarationTree))
                    && ((VariableTree) declarationTree).getModifiers().getAnnotations().isEmpty()) {
                // The programmer did not write the type. It is that of the record component, which
                // atRecordPattern has adapted. Its expressions can contain variables of the same
                // record pattern, which are not in scope at the declaration.
                return;
            }
            // Treat binding variables the same as local variables.
            variableKind = ElementKind.LOCAL_VARIABLE;
        }
        switch (variableKind) {
            case PARAMETER:
                TreePath pathTillEnclTree =
                        TreePathUtil.pathTillOfKind(pathToVariableDecl, METHOD_OR_LAMBDA);
                if (pathTillEnclTree == null) {
                    throw new BugInCF("no enclosing method or lambda found for " + variableElt);
                }
                Tree enclTree = pathTillEnclTree.getLeaf();

                if (enclTree instanceof MethodTree) {
                    MethodTree methodDeclTree = (MethodTree) enclTree;
                    StringToJavaExpression stringToJavaExpr =
                            stringExpr ->
                                    StringToJavaExpression.atMethodBody(
                                            stringExpr, methodDeclTree, atypeFactory.getChecker());
                    if (debugStringToJavaExpression) {
                        System.out.printf(
                                "atVariableDeclaration(%s, %s, %s) 1 created %s%n",
                                type,
                                TreeUtils.toStringTruncated(declarationTree, 65),
                                variableElt,
                                stringToJavaExpr);
                    }
                    convertAnnotatedTypeMirror(stringToJavaExpr, type);
                } else {
                    // Lambdas can use local variables defined in the enclosing method, so allow
                    // identifiers to be locals in scope at the location of the lambda.
                    StringToJavaExpression stringToJavaExpr =
                            stringExpr ->
                                    StringToJavaExpression.atLambdaParameter(
                                            stringExpr,
                                            (LambdaExpressionTree) enclTree,
                                            pathToVariableDecl.getParentPath(),
                                            atypeFactory.getChecker());
                    if (debugStringToJavaExpression) {
                        System.out.printf(
                                "atVariableDeclaration(%s, %s, %s) 2 created %s%n",
                                type,
                                TreeUtils.toStringTruncated(declarationTree, 65),
                                variableElt,
                                stringToJavaExpr);
                    }
                    convertAnnotatedTypeMirror(stringToJavaExpr, type);
                }
                break;

            case LOCAL_VARIABLE:
            case RESOURCE_VARIABLE:
            case EXCEPTION_PARAMETER:
                StringToJavaExpression stringToJavaExprVar =
                        stringExpr ->
                                StringToJavaExpression.atPath(
                                        stringExpr, pathToVariableDecl, atypeFactory.getChecker());
                if (debugStringToJavaExpression) {
                    System.out.printf(
                            "atVariableDeclaration(%s, %s, %s) 3 created %s%n",
                            type,
                            TreeUtils.toStringTruncated(declarationTree, 65),
                            variableElt,
                            stringToJavaExprVar);
                }
                convertAnnotatedTypeMirror(stringToJavaExprVar, type);
                break;

            case FIELD:
            case ENUM_CONSTANT:
                StringToJavaExpression stringToJavaExprField =
                        stringExpr ->
                                StringToJavaExpression.atFieldDecl(
                                        stringExpr, variableElt, atypeFactory.getChecker());
                if (debugStringToJavaExpression) {
                    System.out.printf(
                            "atVariableDeclaration(%s, %s, %s) 4 created %s%n",
                            type,
                            TreeUtils.toStringTruncated(declarationTree, 65),
                            variableElt,
                            stringToJavaExprField);
                }
                if (declarationTree instanceof IdentifierTree
                        && !ElementUtils.isStatic(variableElt)
                        && !TreeUtils.isExplicitThisDereference((IdentifierTree) declarationTree)
                        && !InternalUtils.isSuperName(variableElt.getSimpleName())) {
                    // A use of the field. Its receiver is the `this` of a class that can hide or
                    // overload the member that the expression names.
                    IdentifierTree useSite = (IdentifierTree) declarationTree;
                    JavaExpression receiver =
                            ((FieldAccess)
                                            JavaExpression.fromTree(
                                                    useSite,
                                                    TreeUtils.typeOf(
                                                            TreePathUtil.enclosingClass(
                                                                    pathToVariableDecl))))
                                    .getReceiver();
                    StringToJavaExpression atDeclaration = stringToJavaExprField;
                    stringToJavaExprField =
                            writableAt(
                                    stringExpr ->
                                            atDeclaration
                                                    .toJavaExpression(stringExpr)
                                                    .atFieldAccess(receiver, variableElt),
                                    useSite);
                }
                convertAnnotatedTypeMirror(stringToJavaExprField, type);
                break;

            default:
                throw new BugInCF(
                        "unexpected element kind " + variableElt.getKind() + " for " + variableElt);
        }
    }

    /**
     * Standardize the Java expressions in annotations in written in the {@code expressionTree}.
     * Also, converts the parameter syntax, e.g. "#1", to the parameter name.
     *
     * <p>{@code expressionTree} must be an expressions which can contain explicitly written
     * annotations, namely a {@link NewClassTree}, {@link com.sun.source.tree.NewArrayTree}, or
     * {@link com.sun.source.tree.TypeCastTree}. For example, this method standardizes the {@code
     * KeyFor} annotation in {@code (@KeyFor("map") String) key }.
     *
     * @param annotatedType its type; is side-effected by this method
     * @param expressionTree a {@link NewClassTree}, {@link com.sun.source.tree.NewArrayTree}, or
     *     {@link com.sun.source.tree.TypeCastTree}
     */
    public void atExpression(AnnotatedTypeMirror annotatedType, ExpressionTree expressionTree) {
        if (!hasDependentType(annotatedType)) {
            return;
        }

        TreePath path = atypeFactory.getPath(expressionTree);
        if (path == null) {
            return;
        }
        StringToJavaExpression stringToJavaExpr =
                stringExpr ->
                        StringToJavaExpression.atPath(stringExpr, path, atypeFactory.getChecker());
        if (debugStringToJavaExpression) {
            System.out.printf(
                    "atExpression(%s, %s) created %s%n",
                    annotatedType,
                    TreeUtils.toStringTruncated(expressionTree, 65),
                    stringToJavaExpr);
        }
        convertAnnotatedTypeMirror(stringToJavaExpr, annotatedType);
    }

    /**
     * Standardize the Java expressions in annotations in a type. Converts the parameter syntax,
     * e.g. "#2", to the parameter name.
     *
     * @param type the type to standardize; is side-effected by this method
     * @param elt the element whose type is {@code type}
     */
    public void atLocalVariable(AnnotatedTypeMirror type, Element elt) {
        if (!hasDependentType(type)) {
            return;
        }

        switch (elt.getKind()) {
            case PARAMETER:
            case LOCAL_VARIABLE:
            case RESOURCE_VARIABLE:
            case EXCEPTION_PARAMETER:
                Tree declarationTree = atypeFactory.declarationFromElement(elt);
                if (declarationTree == null) {
                    if (elt.getKind() == ElementKind.PARAMETER) {
                        // The tree might be null when
                        // org.checkerframework.framework.flow.CFAbstractTransfer.getValueFromFactory() gets the
                        // assignment context for a pseudo assignment of an argument to a method
                        // parameter.
                        return;
                    }
                    throw new BugInCF(this.getClass() + ": tree not found");
                } else if (TreeUtils.typeOf(declarationTree) == null) {
                    // org.checkerframework.framework.flow.CFAbstractTransfer.getValueFromFactory()
                    // gets the assignment context for a pseudo assignment of an argument to a
                    // method parameter.
                    return;
                }

                atVariableDeclaration(type, declarationTree, (VariableElement) elt);
                return;

            default:
                // It's not a local variable (it might be METHOD, CONSTRUCTOR, CLASS, or INTERFACE,
                // for example), so there is nothing to do.
                break;
        }
    }

    /** Thrown when a non-parameter local variable is found. */
    @SuppressWarnings("serial")
    private static class FoundLocalVarException extends RuntimeException {
        /** Creates a FoundLocalVarException. */
        FoundLocalVarException() {}
    }

    /**
     * Viewpoint-adapt all dependent type annotations to the method declaration, {@code
     * methodDeclTree}. This method changes occurrences of formal parameter names to the "#2"
     * syntax, and it removes expressions that contain other local variables.
     *
     * <p>If a Java expression in {@code atm} references local variables (other than formal
     * parameters), the expression is removed from the annotation. This could result in dependent
     * type annotations with empty lists of expressions. If this is a problem, a subclass can
     * override {@link #buildAnnotation(AnnotationMirror, Map)} to do something besides creating an
     * annotation with a empty list.
     *
     * @param atm type to viewpoint-adapt; is side-effected by this method
     * @param methodDeclTree the method declaration to which the annotations are viewpoint-adapted
     */
    public void delocalize(AnnotatedTypeMirror atm, MethodTree methodDeclTree) {
        if (!hasDependentType(atm)) {
            return;
        }

        TreePath pathToMethodDecl = atypeFactory.getPath(methodDeclTree);
        ExecutableElement methodElement = TreeUtils.elementFromDeclaration(methodDeclTree);
        List<FormalParameter> parameters = JavaExpression.getFormalParameters(methodElement);
        List<JavaExpression> paramsAsLocals =
                JavaExpression.getParametersAsLocalVariables(methodElement);

        StringToJavaExpression stringToJavaExpr =
                expression -> {
                    JavaExpression javaExpr;
                    try {
                        javaExpr =
                                StringToJavaExpression.atPath(
                                        expression, pathToMethodDecl, atypeFactory.getChecker());
                    } catch (JavaExpressionParseException ex) {
                        return null;
                    }
                    JavaExpressionConverter jec =
                            new JavaExpressionConverter() {
                                @Override
                                protected JavaExpression visitLocalVariable(
                                        LocalVariable localVarExpr, Void unused) {
                                    int index = paramsAsLocals.indexOf(localVarExpr);
                                    if (index == -1) {
                                        throw new FoundLocalVarException();
                                    }
                                    return parameters.get(index);
                                }
                            };
                    try {
                        return jec.convert(javaExpr);
                    } catch (FoundLocalVarException ex) {
                        return null;
                    }
                };
        if (debugStringToJavaExpression) {
            System.out.printf(
                    "delocalize(%s, %s) created %s%n",
                    atm, TreeUtils.toStringTruncated(methodDeclTree, 65), stringToJavaExpr);
        }
        convertAnnotatedTypeMirror(stringToJavaExpr, atm);
    }

    /**
     * Delocalizes dependent type annotations in {@code atm} so that they can be placed on the
     * declaration of the given method or constructor being invoked. Used by whole program inference
     * to infer dependent types for method/constructor parameters based on the actual arguments used
     * at call sites.
     *
     * @param atm the annotated type mirror to delocalize
     * @param invocationTree the method or constructor invocation
     * @param arguments the actual arguments to the method or constructor
     * @param receiver the actual receiver, if there was one; null if not
     * @param methodElt the declaration of the method or constructor being invoked
     */
    public void delocalizeAtCallsite(
            AnnotatedTypeMirror atm,
            Tree invocationTree,
            List<Node> arguments,
            @Nullable Node receiver,
            ExecutableElement methodElt) {

        // TODO: this method should also take the receiver parameter, if there was one at the
        // callsite, as an argument. Before it does, WPI needs to infer receiver types from
        // callsites.

        if (!hasDependentType(atm)) {
            return;
        }

        // For use in stringToJavaExpr below, to avoid re-computation. Especially
        // important for the TreePath, which is expensive to compute.
        List<JavaExpression> argsAsExprs =
                CollectionsPlume.mapList(LocalVariable::fromNode, arguments);
        JavaExpression receiverAsExpr = receiver == null ? null : LocalVariable.fromNode(receiver);
        TreePath path = atypeFactory.getPath(invocationTree);

        StringToJavaExpression stringToJavaExpr =
                stringExpr -> {
                    JavaExpression expr =
                            StringToJavaExpression.atPath(
                                    stringExpr, path, atypeFactory.getChecker());
                    JavaExpressionConverter jec =
                            new JavaExpressionConverter() {
                                @Override
                                public JavaExpression convert(JavaExpression javaExpr) {
                                    // if javaExpr is an argument to the method,
                                    // then return formal parameter expression.
                                    int index = argsAsExprs.indexOf(javaExpr);
                                    if (index != -1) {
                                        return FormalParameter.getFormalParameters(methodElt)
                                                .get(index);
                                    }
                                    if (javaExpr.equals(receiverAsExpr)) {
                                        return new ThisReference(
                                                ElementUtils.enclosingTypeElement(methodElt)
                                                        .asType());
                                    }
                                    return super.convert(javaExpr);
                                }

                                // Local variables and this references at the call site that do not
                                // correspond to any parameter need to be removed from the dependent
                                // type annotation, which returning null from these methods
                                // accomplishes.
                                @Override
                                public JavaExpression visitLocalVariable(
                                        LocalVariable local, Void unused) {
                                    throw new FoundLocalVarException();
                                }

                                @Override
                                public JavaExpression visitThisReference(
                                        ThisReference thisRef, Void unused) {
                                    throw new FoundLocalVarException();
                                }

                                @Override
                                public JavaExpression visitSuperReference(
                                        SuperReference superRef, Void unused) {
                                    throw new FoundLocalVarException();
                                }
                            };

                    try {
                        return jec.convert(expr);
                    } catch (FoundLocalVarException ex) {
                        return null;
                    }
                };

        convertAnnotatedTypeMirror(stringToJavaExpr, atm);
    }

    /**
     * Calls {@link #convertAnnotationMirror(StringToJavaExpression, AnnotationMirror)} on each
     * annotation mirror on type with {@code stringToJavaExpr}. And replaces the annotation with the
     * one created by {@code convertAnnotationMirror}, if it's not null. If it is null, the original
     * annotation is used. See {@link #convertAnnotationMirror(StringToJavaExpression,
     * AnnotationMirror)} for more details.
     *
     * @param stringToJavaExpr function to convert a string to a {@link JavaExpression}
     * @param type the type that is side-effected by this method
     */
    protected void convertAnnotatedTypeMirror(
            StringToJavaExpression stringToJavaExpr, AnnotatedTypeMirror type) {
        this.annotatedTypeReplacer.visit(
                type, anno -> convertAnnotationMirror(stringToJavaExpr, anno));
    }

    /**
     * Given an annotation {@code anno}, this method builds a new annotation with the Java
     * expressions transformed according to {@code stringToJavaExpr}. If {@code anno} is not a
     * dependent type annotation, {@code null} is returned.
     *
     * <p>If {@code stringToJavaExpr} returns {@code null}, then that expression is removed from the
     * returned annotation.
     *
     * <p>Instead of overriding this method, subclasses can override the following methods to change
     * the behavior of this class:
     *
     * <ul>
     *   <li>{@link #shouldPassThroughExpression(String)}: to control which expressions are skipped.
     *       If this method returns true, then the expression string is not parsed and is included
     *       in the new annotation unchanged.
     *   <li>{@link #transform(JavaExpression)}: make changes to the JavaExpression produced by
     *       {@code stringToJavaExpr}.
     *   <li>{@link #buildAnnotation(AnnotationMirror, Map)}: to change the annotation returned by
     *       this method.
     * </ul>
     *
     * @param stringToJavaExpr function that converts strings to {@code JavaExpression}s
     * @param anno annotation mirror
     * @return an annotation created by applying {@code stringToJavaExpr} to all expression strings
     *     in {@code anno}, or null if there would be no effect
     */
    public @Nullable AnnotationMirror convertAnnotationMirror(
            StringToJavaExpression stringToJavaExpr, AnnotationMirror anno) {
        if (!isExpressionAnno(anno)) {
            return null;
        }

        Map<ExecutableElement, List<JavaExpression>> newElements = new HashMap<>();
        for (ExecutableElement element : getListOfExpressionElements(anno)) {
            List<String> expressionStrings =
                    AnnotationUtils.getElementValueArray(
                            anno, element, String.class, Collections.emptyList());
            List<JavaExpression> javaExprs = new ArrayList<>(expressionStrings.size());
            newElements.put(element, javaExprs);
            for (String expression : expressionStrings) {
                JavaExpression result;
                if (shouldPassThroughExpression(expression)) {
                    result = new PassThroughExpression(objectTM, expression);
                } else {
                    try {
                        result = stringToJavaExpr.toJavaExpression(expression);
                        if (result != null && containsUnwritableUnknown(result)) {
                            if (OperandChanges.containsChangedOperand(result)) {
                                result = createError(expression, CHANGED_OPERAND);
                            } else {
                                result = createError(expression, CANNOT_BE_EXPRESSED);
                                createdInexpressibleError = true;
                            }
                        }
                    } catch (JavaExpressionParseException e) {
                        result = createError(expression, e);
                    }
                }

                if (result != null) {
                    result = transform(result);
                    javaExprs.add(result);
                }
            }
        }
        return buildAnnotation(anno, newElements);
    }

    /**
     * This method is for subclasses to override to change JavaExpressions in some way before they
     * are inserted into new annotations. This method is called after parsing and
     * viewpoint-adaptation have occurred. {@code javaExpr} may be a {@link
     * DependentTypesHelper.PassThroughExpression}.
     *
     * <p>If {@code null} is returned then the expression is not added to the new annotation.
     *
     * <p>The default implementation returns the argument, but subclasses may override it.
     *
     * @param javaExpr a JavaExpression
     * @return a transformed JavaExpression or {@code null} if no transformation exists
     */
    protected @Nullable JavaExpression transform(JavaExpression javaExpr) {
        return javaExpr;
    }

    /**
     * Returns true if {@code expression} should be passed to the new annotation unchanged. If this
     * method returns true, the {@code expression} is not parsed.
     *
     * <p>The default implementation returns true if the {@code expression} is an expression error
     * according to {@link DependentTypesError#isExpressionError(String)}. Subclasses may override
     * this method to add additional logic.
     *
     * @param expression an expression string in a dependent types annotation
     * @return true if {@code expression} should be passed through unchanged to the new annotation
     */
    protected boolean shouldPassThroughExpression(String expression) {
        return DependentTypesError.isExpressionError(expression);
    }

    /**
     * Create a new annotation of the same type as {@code originalAnno} using the provided {@code
     * elementMap}.
     *
     * @param originalAnno the annotation passed to {@link
     *     #convertAnnotationMirror(StringToJavaExpression, AnnotationMirror)} (this method is a
     *     helper method for {@link #convertAnnotationMirror(StringToJavaExpression,
     *     AnnotationMirror)})
     * @param elementMap a mapping from element of {@code originalAnno} to {@code JavaExpression}s
     * @return an annotation created from {@code elementMap}
     */
    protected AnnotationMirror buildAnnotation(
            AnnotationMirror originalAnno,
            Map<ExecutableElement, List<JavaExpression>> elementMap) {
        AnnotationBuilder builder =
                new AnnotationBuilder(
                        atypeFactory.getProcessingEnv(),
                        AnnotationUtils.annotationName(originalAnno));
        builder.copyElementValuesFromAnnotation(originalAnno, elementMap.keySet());
        for (Map.Entry<ExecutableElement, List<JavaExpression>> entry : elementMap.entrySet()) {
            List<String> strings =
                    CollectionsPlume.mapList(JavaExpression::toString, entry.getValue());
            builder.setValue(entry.getKey(), strings);
        }
        return builder.build();
    }

    /**
     * A {@link JavaExpression} that does not represent a {@link JavaExpression}, but rather allows
     * an expression string to be converted to a JavaExpression and then to a string without
     * parsing.
     */
    static class PassThroughExpression extends Unknown {
        /** Some string. */
        public final String string;

        /**
         * Creates a PassThroughExpression.
         *
         * @param type some type
         * @param string the string to convert to a JavaExpression
         */
        public PassThroughExpression(TypeMirror type, String string) {
            super(type);
            this.string = string;
        }

        @Override
        public String toString() {
            return string;
        }
    }

    /**
     * Creates a {@link JavaExpression} representing the exception thrown when parsing {@code
     * expression}.
     *
     * @param expression an expression that caused {@code e} when parsed
     * @param e the exception thrown when parsing {@code expression}
     * @return a Java expression
     */
    protected PassThroughExpression createError(String expression, JavaExpressionParseException e) {
        return new PassThroughExpression(
                objectTM, new DependentTypesError(expression, e).toString());
    }

    /**
     * Creates a {@link JavaExpression} representing the error caused when parsing {@code
     * expression}
     *
     * @param expression an expression that caused {@code error} when parsed
     * @param error the error message caused by {@code expression}
     * @return a Java expression
     */
    protected PassThroughExpression createError(String expression, String error) {
        return new PassThroughExpression(
                objectTM, new DependentTypesError(expression, error).toString());
    }

    /**
     * Applies the passed function to each annotation in the given {@link AnnotatedTypeMirror}. If
     * the function returns a non-null annotation, then the original annotation is replaced with the
     * result. If the function returns null, the original annotation is retained.
     */
    private class AnnotatedTypeReplacer
            extends AnnotatedTypeScanner<Void, Function<AnnotationMirror, AnnotationMirror>> {

        @Override
        public Void visitTypeVariable(
                AnnotatedTypeMirror.AnnotatedTypeVariable type,
                Function<AnnotationMirror, AnnotationMirror> func) {
            if (hasVisited(type)) {
                return null;
            }
            markVisited(type, null);

            // If the type variable has a primary annotation, then it is viewpoint-adapted before
            // this method is called.  The viewpoint-adapted primary annotation was already copied
            // to the upper and lower bounds.  These annotations cannot be viewpoint-adapted again,
            // so remove them, viewpoint-adapt any other annotations in the bound, and then add them
            // back.
            AnnotationMirrorSet primarys = type.getAnnotations();
            type.getLowerBound().removeAnnotations(primarys);
            Void r = scan(type.getLowerBound(), func);
            type.getLowerBound().addAnnotations(primarys);
            markVisited(type, r);

            type.getUpperBound().removeAnnotations(primarys);
            r = scanAndReduce(type.getUpperBound(), func, r);
            type.getUpperBound().addAnnotations(primarys);
            markVisited(type, r);
            return r;
        }

        @Override
        protected Void scan(
                AnnotatedTypeMirror type, Function<AnnotationMirror, AnnotationMirror> func) {
            if (hasVisited(type)) {
                return null;
            }
            AnnotationMirrorSet primary = type.getAnnotations();
            if (!primary.isEmpty()) {
                // Snapshot into a fresh set so the loop below can mutate
                // type.getAnnotations() safely via removeAnnotation/addAnnotation.
                for (AnnotationMirror anno : new AnnotationMirrorSet(primary)) {
                    AnnotationMirror newAnno = func.apply(anno);
                    if (newAnno != null) {
                        if (type.getKind() == TypeKind.INTERSECTION) {
                            // Do not add an annotation to a type variable among the bounds.
                            ((AnnotatedIntersectionType) type)
                                    .restrictBounds(Collections.singletonList(newAnno));
                            continue;
                        }
                        // This code must remove and then add, rather than call `replace`, because
                        // a type may have multiple annotations with the same class, but different
                        // elements.  (This is a bug; see
                        // https://github.com/typetools/checker-framework/issues/4451 .)
                        // AnnotatedTypeMirror#replace only removes one annotation that is in the
                        // same hierarchy as the passed argument.
                        type.removeAnnotation(anno);
                        if (!isRedundantInexpressible(newAnno, type.getAnnotations())) {
                            type.addAnnotation(newAnno);
                        }
                    }
                }
            }
            return super.scan(type, func);
        }
    }

    //
    // Methods that check and report errors
    //

    /**
     * Reports an expression.unparsable.type.invalid error for each Java expression in the given
     * type that is an expression error string, except for the value of a changed operand.
     *
     * @param atm annotated type to check for expression errors
     * @param errorTree the tree at which to report any found errors
     */
    public void checkTypeForErrorExpressions(AnnotatedTypeMirror atm, Tree errorTree) {
        if (!hasDependentAnnotations()) {
            return;
        }

        List<DependentTypesError> errors = new ArrayList<>();
        for (DependentTypesError error : expressionErrorCollector.visit(atm)) {
            // A type that comes from the result of a call, such as that of a lambda parameter, can
            // contain the value of a changed operand. Nobody wrote an invalid expression.
            if (!isChangedOperandError(error)) {
                errors.add(error);
            }
        }
        if (errors.isEmpty()) {
            return;
        }

        // Report the error at the type rather than at the variable.
        if (errorTree instanceof VariableTree) {
            Tree typeTree = ((VariableTree) errorTree).getType();
            // Don't report the error at the type if the type is not present in source code.
            if (typeTree != null && ((JCTree) typeTree).getPreferredPosition() != -1) {
                ModifiersTree modifiers = ((VariableTree) errorTree).getModifiers();
                errorTree = typeTree;
                for (AnnotationTree annoTree : modifiers.getAnnotations()) {
                    String annoString = annoTree.toString();
                    for (String annoName : annoToElements.keySet()) {
                        // TODO: Simple string containment seems too simplistic.  At least check for
                        // a word boundary.
                        if (annoString.contains(annoName)) {
                            errorTree = annoTree;
                            break;
                        }
                    }
                }
            }
        }
        reportErrors(errorTree, errors);
    }

    /**
     * Report the given errors as "expression.unparsable.type.invalid".
     *
     * @param errorTree where to report the errors
     * @param errors the errors to report
     */
    protected void reportErrors(Tree errorTree, List<DependentTypesError> errors) {
        SourceChecker checker = atypeFactory.getChecker();
        for (DependentTypesError dte : errors) {
            checker.reportError(errorTree, "expression.unparsable.type.invalid", dte.format());
        }
    }

    /**
     * Returns a list of {@link DependentTypesError}s for all the Java expression elements of the
     * annotation that are an error string as specified by DependentTypesError#isExpressionError.
     *
     * @param am an annotation
     * @return a list of {@link DependentTypesError}s for the error strings in the given annotation
     */
    private List<DependentTypesError> errorElements(AnnotationMirror am) {
        assert hasDependentAnnotations();

        List<DependentTypesError> errors = null;

        for (ExecutableElement element : getListOfExpressionElements(am)) {
            // It's always an array, not a single value, because @JavaExpression may only be written
            // on an annotation element of type String[].
            List<String> value =
                    AnnotationUtils.getElementValueArray(
                            am, element, String.class, Collections.emptyList());
            for (String v : value) {
                if (DependentTypesError.isExpressionError(v)) {
                    if (errors == null) {
                        errors = new ArrayList<>();
                    }
                    errors.add(DependentTypesError.unparse(v));
                }
            }
        }
        return errors == null ? Collections.emptyList() : errors;
    }

    /**
     * Returns true if any Java expression element of the given annotation is an expression error
     * string. Like {@link #errorElements} but allocates no list and short-circuits.
     *
     * @param am an annotation
     * @return true if at least one expression element is an error string
     */
    private boolean hasErrorElement(AnnotationMirror am) {
        assert hasDependentAnnotations();
        for (ExecutableElement element : getListOfExpressionElements(am)) {
            List<String> value =
                    AnnotationUtils.getElementValueArray(
                            am, element, String.class, Collections.emptyList());
            for (String v : value) {
                if (DependentTypesError.isExpressionError(v)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Reports a flowexpr.parse.error error for each Java expression in the given annotation that is
     * an expression error string, except for the value of a changed operand.
     *
     * @param annotation annotation to check
     * @param errorTree location at which to issue errors
     */
    public void checkAnnotationForErrorExpressions(AnnotationMirror annotation, Tree errorTree) {
        if (!hasDependentAnnotations()) {
            return;
        }

        List<DependentTypesError> errors = errorElements(annotation);
        if (errors.isEmpty()) {
            return;
        }
        SourceChecker checker = atypeFactory.getChecker();
        for (DependentTypesError error : errors) {
            // The caller reports that the contract is not satisfied.
            if (!isChangedOperandError(error)) {
                checker.reportError(errorTree, "flowexpr.parse.error", error);
            }
        }
    }

    /**
     * Reports an expression.unparsable.type.invalid error for each Java expression in the given
     * class declaration AnnotatedTypeMirror that is an expression error string. Note that this
     * reports errors in the class declaration itself, not the body or extends/implements clauses.
     *
     * @param classTree class to check
     * @param type annotated type of the class
     */
    public void checkClassForErrorExpressions(ClassTree classTree, AnnotatedDeclaredType type) {
        if (!hasDependentAnnotations()) {
            return;
        }

        // TODO: check that invalid annotations in type variable bounds are properly
        // formatted. They are part of the type, but the output isn't nicely formatted.
        checkTypeForErrorExpressions(type, classTree);
    }

    /**
     * Reports an expression.unparsable.type.invalid error for each Java expression in the method
     * declaration AnnotatedTypeMirror that is an expression error string.
     *
     * @param methodDeclTree method to check
     * @param type annotated type of the method
     */
    public void checkMethodForErrorExpressions(
            MethodTree methodDeclTree, AnnotatedExecutableType type) {
        if (!hasDependentAnnotations()) {
            return;
        }

        // Parameters and receivers are checked by visitVariable
        // So only type parameters and return type need to be checked here.

        checkTypeVariablesForErrorExpressions(methodDeclTree, type);
        // Check return type
        if (type.getReturnType().getKind() != TypeKind.VOID) {
            AnnotatedTypeMirror returnType = atypeFactory.getMethodReturnType(methodDeclTree);
            Tree treeForError =
                    TreeUtils.isConstructor(methodDeclTree)
                            ? methodDeclTree
                            : methodDeclTree.getReturnType();
            checkTypeForErrorExpressions(returnType, treeForError);
        }
    }

    /**
     * Reports an expression.unparsable.type.invalid error for each Java expression in the given
     * type variables that is an expression error string.
     *
     * @param tree a method declaration
     * @param methodType annotated type of the method
     */
    private void checkTypeVariablesForErrorExpressions(
            MethodTree tree, AnnotatedExecutableType methodType) {
        for (int i = 0; i < methodType.getTypeVariables().size(); i++) {
            AnnotatedTypeMirror atm = methodType.getTypeVariables().get(i);
            StringToJavaExpression stringToJavaExpr =
                    stringExpr ->
                            StringToJavaExpression.atMethodBody(
                                    stringExpr, tree, atypeFactory.getChecker());
            if (debugStringToJavaExpression) {
                System.out.printf(
                        "checkTypeVariablesForErrorExpressions(%s, %s) created %s%n",
                        tree, methodType, stringToJavaExpr);
            }
            convertAnnotatedTypeMirror(stringToJavaExpr, atm);
            checkTypeForErrorExpressions(atm, tree.getTypeParameters().get(i));
        }
    }

    /**
     * Returns true if {@code am} is an expression annotation, that is, an annotation whose element
     * is a Java expression.
     *
     * @param am an annotation
     * @return true if {@code am} is an expression annotation
     */
    public boolean isExpressionAnno(AnnotationMirror am) {
        if (!hasDependentAnnotations()) {
            return false;
        }
        return annoToElements.containsKey(AnnotationUtils.annotationName(am));
    }

    /**
     * Checks all dependent type annotations in the given annotated type to see if the expression
     * string is an error string as specified by DependentTypesError#isExpressionError. If the
     * annotated type has any errors, then a non-empty list of {@link DependentTypesError} is
     * returned.
     */
    private class ExpressionErrorCollector
            extends SimpleAnnotatedTypeScanner<List<DependentTypesError>, Void> {

        /** Create ExpressionErrorCollector. */
        private ExpressionErrorCollector() {
            super(
                    (AnnotatedTypeMirror type, Void aVoid) -> {
                        List<DependentTypesError> errors = null;
                        for (AnnotationMirror am : type.getAnnotations()) {
                            if (isExpressionAnno(am)) {
                                List<DependentTypesError> annoErrors = errorElements(am);
                                if (!annoErrors.isEmpty()) {
                                    if (errors == null) {
                                        errors = new ArrayList<>();
                                    }
                                    errors.addAll(annoErrors);
                                }
                            }
                        }
                        return errors == null ? Collections.emptyList() : errors;
                    },
                    DependentTypesHelper::concatenate,
                    Collections.emptyList());
        }
    }

    /**
     * Replaces a dependent type annotation with a parse error, other than an expression that cannot
     * be expressed here, with the top qualifier in the hierarchy.
     */
    protected class ErrorAnnoReplacer extends SimpleAnnotatedTypeScanner<Void, Void> {

        /** Create an ErrorAnnoReplacer. */
        private ErrorAnnoReplacer() {
            super((AnnotatedTypeMirror type, Void aVoid) -> {
                replaceParseErrorAnnotationsWithTop(type);
                return null;
            });
        }
    }

    /**
     * Returns true if {@code expr} contains an {@link Unknown} that was not created from an
     * expression. Its string "?" does not denote it, and the strings of two different ones are
     * equal. (The string of an {@link Unknown} that was created from an expression is the source
     * text of that expression.)
     *
     * @param expr a Java expression
     * @return true if {@code expr} contains an {@link Unknown} that was not created from an
     *     expression
     */
    protected static boolean containsUnwritableUnknown(JavaExpression expr) {
        if (!expr.containsUnknown()) {
            return false;
        }
        boolean[] found = {false};
        new JavaExpressionScanner<Void>() {
            @Override
            protected Void visitUnknown(Unknown unknownExpr, Void unused) {
                if (!unknownExpr.hasOriginalExpression()) {
                    found[0] = true;
                }
                return null;
            }
        }.scan(expr, null);
        return found[0];
    }

    /**
     * Returns a view of {@code stringToJavaExpr}, which viewpoint-adapts an expression to {@code
     * useSite}, that returns an {@link Unknown} for an expression whose string denotes something
     * else at {@code useSite}.
     *
     * @param stringToJavaExpr parses a string and viewpoint-adapts the result to {@code useSite}
     * @param useSite an invocation, a field access, or a record pattern
     * @return a view of {@code stringToJavaExpr} that returns only expressions that can be written
     *     at {@code useSite}
     */
    protected StringToJavaExpression writableAt(
            StringToJavaExpression stringToJavaExpr, Tree useSite) {
        return stringExpr -> {
            JavaExpression expr = stringToJavaExpr.toJavaExpression(stringExpr);
            if (OperandChanges.containsChangedOperand(expr)) {
                return createError(stringExpr, CHANGED_OPERAND + locationOf(useSite));
            }
            if (!expr.containsOfClass(FieldAccess.class)
                    && !expr.containsOfClass(MethodCall.class)) {
                // Only the name of a member can denote something else.
                return expr;
            }
            TreePath path = atypeFactory.getPath(useSite);
            if (path == null) {
                path = new TreePath(atypeFactory.getRoot());
            }
            return new UseSiteTypeVisitor(atypeFactory.getProcessingEnv(), path).visit(expr, null)
                            == null
                    ? new Unknown(expr.getType())
                    : expr;
        };
    }

    /**
     * Returns true if an error is {@link #CHANGED_OPERAND}. The result of {@link #locationOf} can
     * follow the message.
     *
     * @param error an error
     * @return true if {@code error} is about the value of a changed operand
     */
    private static boolean isChangedOperandError(DependentTypesError error) {
        return error.error.startsWith(CHANGED_OPERAND);
    }

    /**
     * Returns the location of an invocation for an error {@link #CHANGED_OPERAND}. Annotations with
     * the same error are equal, but the changed operands of two invocations are different values,
     * so their errors must differ. In one method body, the preferred positions of two invocations
     * that are written in the source code differ.
     *
     * @param invocation an invocation
     * @return the line and column of {@code invocation}, or its offset in the file if javac does
     *     not have line numbers, as the end of an error message
     */
    private String locationOf(Tree invocation) {
        CompilationUnitTree root = atypeFactory.getRoot();
        long position = ((JCTree) invocation).getPreferredPosition();
        // The line map is null if the -g option excludes line numbers, as -g:none does.
        LineMap lineMap = root == null ? null : root.getLineMap();
        if (lineMap == null || position < 0) {
            return " (position " + position + ")";
        }
        return String.format(
                " (line %d, column %d)",
                lineMap.getLineNumber(position), lineMap.getColumnNumber(position));
    }

    /**
     * Replaces each primary dependent type annotation of {@code type} that contains an expression
     * that cannot be expressed here with the top qualifier of its hierarchy.
     *
     * @param type the type whose primary annotations to replace; is side-effected by this method
     */
    protected void replaceInexpressibleAnnotationsWithTop(AnnotatedTypeMirror type) {
        replaceAnnotationsWithTop(type, this::hasInexpressibleElement);
    }

    /**
     * Replaces each primary dependent type annotation of {@code type} that has a parse error, other
     * than an expression that cannot be expressed here, with the top qualifier of its hierarchy.
     *
     * @param type the type whose primary annotations to replace; is side-effected by this method
     */
    private void replaceParseErrorAnnotationsWithTop(AnnotatedTypeMirror type) {
        replaceAnnotationsWithTop(type, am -> hasErrorElement(am) && !hasInexpressibleElement(am));
    }

    /**
     * Replaces each primary dependent type annotation of {@code type} that satisfies {@code
     * predicate} with the top qualifier of its hierarchy.
     *
     * @param type the type whose primary annotations to replace; is side-effected by this method
     * @param predicate which dependent type annotations to replace
     */
    private void replaceAnnotationsWithTop(
            AnnotatedTypeMirror type, Predicate<AnnotationMirror> predicate) {
        AnnotationMirrorSet replacementAnnos = null;
        for (AnnotationMirror am : type.getAnnotations()) {
            if (isExpressionAnno(am) && predicate.test(am)) {
                if (replacementAnnos == null) {
                    replacementAnnos = new AnnotationMirrorSet();
                }
                replacementAnnos.add(atypeFactory.getQualifierHierarchy().getTopAnnotation(am));
            }
        }
        if (replacementAnnos != null) {
            type.replaceAnnotations(replacementAnnos);
        }
    }

    /**
     * Returns true if {@code am} contains an expression that cannot be expressed here.
     *
     * @param am a dependent type annotation
     * @return true if {@code am} contains an expression that cannot be expressed here
     */
    private boolean hasInexpressibleElement(AnnotationMirror am) {
        for (DependentTypesError error : errorElements(am)) {
            if (error.error.equals(CANNOT_BE_EXPRESSED) || isChangedOperandError(error)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if {@code anno} contains an expression that cannot be expressed here and {@code
     * annos} contains an annotation of the same class that does, too.
     *
     * <p>The type of a field from a class file that version 3.55.1-eisop1 or earlier of the Checker
     * Framework created can have two annotations of the same class that denote the same
     * expressions: the written one and the standardized one. Viewpoint adaptation converts both to
     * the same annotation, except when an expression cannot be expressed: the error records the
     * expression as written, so the two errors differ.
     *
     * @param anno a dependent type annotation
     * @param annos the annotations of a type
     * @return true if {@code anno} and an annotation in {@code annos} of the same class contain an
     *     expression that cannot be expressed here
     */
    private boolean isRedundantInexpressible(AnnotationMirror anno, AnnotationMirrorSet annos) {
        if (!createdInexpressibleError
                || !isExpressionAnno(anno)
                || !hasInexpressibleElement(anno)) {
            return false;
        }
        for (AnnotationMirror other : annos) {
            if (AnnotationUtils.areSameByName(anno, other) && hasInexpressibleElement(other)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reports an error at {@code tree} for each dependent type annotation in {@code methodType}
     * with an expression that cannot be expressed at {@code tree}. {@code methodType} is the type
     * of the method that {@code tree} invokes, after {@link #atMethodInvocation}. Each of its
     * annotations, except the primary annotation of the return type, which is top, can be a
     * requirement that no type is known to satisfy.
     *
     * <p>Only the annotations written on the declaration of the invoked method are
     * viewpoint-adapted at {@code tree}, so this method reports nothing if that declaration has
     * none. An annotation that comes from type variable substitution is reported where it was
     * viewpoint-adapted, such as at the field access or method invocation that is the receiver.
     *
     * <p>A primary annotation of a parameter type is not reported if the corresponding argument has
     * the bottom qualifier in the hierarchy of the annotation, as {@code null} does in most
     * hierarchies: such an argument satisfies every requirement. An annotation on a component of a
     * parameter type, such as a type argument or an array component type, is reported whatever the
     * argument is.
     *
     * @param methodType the type of the invoked method; not modified
     * @param tree a method invocation
     */
    public void checkMethodInvocationForInexpressibleExpressions(
            AnnotatedExecutableType methodType, MethodInvocationTree tree) {
        if (!createdInexpressibleError) {
            return;
        }
        Element element = TreeUtils.elementFromUse(tree);
        if (!hasDependentType(atypeFactory.getFrozenAnnotatedType(element))) {
            return;
        }
        if (inexpressibleErrors(methodType).isEmpty()) {
            return;
        }
        // An argument with the bottom qualifier satisfies every requirement.
        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
        methodType = methodType.deepCopy();
        List<AnnotatedTypeMirror> parameterTypes = methodType.getParameterTypes();
        List<? extends ExpressionTree> arguments = tree.getArguments();
        for (int i = 0; i < Math.min(parameterTypes.size(), arguments.size()); i++) {
            ExpressionTree argument = arguments.get(i);
            replaceAnnotationsWithTop(
                    parameterTypes.get(i),
                    am ->
                            hasInexpressibleElement(am)
                                    && atypeFactory
                                            .getAnnotatedType(argument)
                                            .hasEffectiveAnnotation(
                                                    qualHierarchy.getBottomAnnotation(am)));
        }
        reportInexpressibleExpressions(methodType, tree);
    }

    /**
     * Reports an error at {@code tree} for each dependent type annotation in the type of the field
     * access {@code tree} with an expression that cannot be expressed at {@code tree}. The caller
     * checks that {@link #hasDependentAnnotations()}. Each of its annotations, except the primary
     * annotation if the field is only read, can be a requirement that no type is known to satisfy.
     *
     * <p>{@link #atFieldAccess} and {@link #atVariableDeclaration} viewpoint-adapt both the
     * annotations written on the declaration of the field and those that replace a type variable in
     * it, so this method reports nothing only if the declared type of the field has neither.
     *
     * @param typeSupplier supplies the type of {@code tree}; it is called only if there can be
     *     something to report
     * @param tree a field access
     * @param isAssigned true if {@code tree} is assigned to, so that its primary annotations are
     *     requirements
     */
    public void checkFieldAccessForInexpressibleExpressions(
            Supplier<? extends AnnotatedTypeMirror> typeSupplier,
            ExpressionTree tree,
            boolean isAssigned) {
        Element field = TreeUtils.elementFromUse(tree);
        AnnotatedTypeMirror declaredType = atypeFactory.getFrozenAnnotatedType(field);
        if (!hasDependentType(declaredType)) {
            // Only a type argument can contribute an annotation. In the class that declares the
            // field, an unqualified access does not replace the type variables.
            if (tree instanceof IdentifierTree
                    && field.getEnclosingElement()
                            .equals(
                                    TreeUtils.elementFromDeclaration(
                                            TreePathUtil.enclosingClass(
                                                    atypeFactory.getPath(tree))))) {
                return;
            }
            if (!typeVariableFinder.visit(declaredType)) {
                return;
            }
        }
        // Computing the type of the field access can create the first such error.
        AnnotatedTypeMirror type = typeSupplier.get();
        if (!createdInexpressibleError) {
            return;
        }
        if (!isAssigned) {
            type = type.deepCopy();
            type.clearAnnotations();
        }
        reportInexpressibleExpressions(type, tree);
    }

    /**
     * Reports an error at {@code tree} for each dependent type annotation in {@code type} with an
     * expression that cannot be expressed here.
     *
     * @param type a type
     * @param tree the tree at which to report
     */
    private void reportInexpressibleExpressions(AnnotatedTypeMirror type, Tree tree) {
        reportErrors(tree, inexpressibleErrors(type));
    }

    /**
     * Returns the errors for the dependent type annotations in {@code type} with an expression that
     * cannot be expressed here, without duplicates.
     *
     * @param type a type
     * @return the errors for expressions in {@code type} that cannot be expressed here
     */
    private List<DependentTypesError> inexpressibleErrors(AnnotatedTypeMirror type) {
        List<DependentTypesError> inexpressible = new ArrayList<>();
        for (DependentTypesError error : expressionErrorCollector.visit(type)) {
            if (error.error.equals(CANNOT_BE_EXPRESSED) && !inexpressible.contains(error)) {
                inexpressible.add(error);
            }
        }
        return inexpressible;
    }

    /**
     * Appends list2 to list1 in a new list. If either list is empty, returns the other. Thus, the
     * result may be aliased to one of the arguments and the client should only read, not write
     * into, the result.
     *
     * @param list1 a list
     * @param list2 a list
     * @return the lists, concatenated
     */
    private static List<DependentTypesError> concatenate(
            List<DependentTypesError> list1, List<DependentTypesError> list2) {
        if (list1.isEmpty()) {
            return list2;
        } else if (list2.isEmpty()) {
            return list1;
        }
        List<DependentTypesError> newList = new ArrayList<>(list1.size() + list2.size());
        newList.addAll(list1);
        newList.addAll(list2);
        return newList;
    }

    /**
     * The underlying type of the second parameter is the result of applying type variable
     * substitution to the visited type (the first parameter). This class copies annotations from
     * the visited type to the second formal parameter except for annotations on types that have
     * been substituted.
     */
    protected class ViewpointAdaptedCopier extends DoubleAnnotatedTypeScanner<Void> {

        /** Create a ViewpointAdaptedCopier. */
        private ViewpointAdaptedCopier() {}

        @Override
        protected Void scan(AnnotatedTypeMirror from, AnnotatedTypeMirror to) {
            if (from == null || to == null) {
                return null;
            }
            AnnotationMirrorSet replacements = new AnnotationMirrorSet();
            for (String vpa : dependentAnnoNames) {
                AnnotationMirror anno = from.getAnnotation(vpa);
                if (anno != null) {
                    // Only replace annotations that might have been changed.
                    replacements.add(anno);
                }
            }
            to.replaceAnnotations(replacements);

            if (from.getKind() != to.getKind()
                    || (from.getKind() == TypeKind.TYPEVAR
                            && TypesUtils.isCapturedTypeVariable(to.getUnderlyingType()))) {
                // If the underlying types don't match, then from has been substituted for a
                // from variable, so don't recur. The primary annotation was copied because
                // the from variable might have had a primary annotation at a use.
                // For example:
                // <T> void method(@KeyFor("a") T t) {...}
                // void use(@KeyFor("b") String s) {
                //      method(s);  // the from of the parameter should be @KeyFor("a") String
                // }
                return null;
            }
            return super.scan(from, to);
        }

        @Override
        protected Void defaultAction(AnnotatedTypeMirror type1, AnnotatedTypeMirror type2) {
            if (type1 == null || type2 == null) {
                return null;
            }
            if (type1.getKind() != type2.getKind()) {
                throw new BugInCF("Should be the same. type: %s p: %s ", type1, type2);
            }
            return null;
        }
    }

    /**
     * Returns true if {@code atm} has any dependent type annotations. If an annotated type does not
     * have a dependent type annotation, then no standardization or viewpoint adaption is performed.
     * (This check avoids calling time-intensive methods unless required.)
     *
     * @param atm a type
     * @return true if {@code atm} has any dependent type annotations
     */
    protected boolean hasDependentType(AnnotatedTypeMirror atm) {
        if (atm == null) {
            return false;
        }
        // This is a test about the type system.
        if (!hasDependentAnnotations()) {
            return false;
        }
        // This is a test about this specific type.
        return hasDependentTypeScanner.visit(atm);
    }

    /** Returns true if the passed AnnotatedTypeMirror has any dependent type annotations. */
    @SuppressWarnings("this-escape")
    private final AnnotatedTypeScanner<Boolean, Void> hasDependentTypeScanner =
            new SimpleAnnotatedTypeScanner<>(
                    (type, __) -> {
                        for (AnnotationMirror annotationMirror : type.getAnnotations()) {
                            if (isExpressionAnno(annotationMirror)) {
                                return true;
                            }
                        }
                        return false;
                    },
                    Boolean::logicalOr,
                    false);
}
