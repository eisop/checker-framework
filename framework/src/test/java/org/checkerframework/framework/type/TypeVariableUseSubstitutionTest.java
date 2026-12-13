package org.checkerframework.framework.type;

import com.sun.source.util.JavacTask;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.testchecker.h1h2checker.H1H2Checker;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.visitor.AnnotatedTypeScanner;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.StringWriter;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeVariable;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Tests the substitution of annotated type variable uses by {@link
 * TypeVariableSubstitutor#substituteWithoutCopyingTypeArguments} and {@link
 * AnnotatedDeclaredType#asUse}: an annotated use keeps its annotations, the type argument and
 * differently annotated uses are not changed, and the components of the type argument are shared,
 * so the size of the type of a class whose type parameters have mutually recursive, annotated
 * bounds grows linearly with the number of type parameters.
 */
public class TypeVariableUseSubstitutionTest {

    /** The numbers of type parameters of the generated mutually recursive classes. */
    private static final int[] SIZES = {2, 4, 6, 8, 12};

    /** The type factory of the checker that compiled {@link #source()}. */
    private static @Nullable AnnotatedTypeFactory factory;

    /** The compiler task, for looking up elements. */
    private static @Nullable JavacTask task;

    /**
     * Returns the name of the generated class with {@code n} type parameters whose bounds refer to
     * all of them, with annotations.
     *
     * @param n a number of type parameters
     * @return the name of the class
     */
    private static String recursiveClassName(int n) {
        return "Recursive" + n;
    }

    /**
     * Returns the source code of the classes that the tests look at.
     *
     * @return the source code of the classes that the tests look at
     */
    private static String source() {
        StringBuilder sb = new StringBuilder();
        sb.append("import org.checkerframework.framework.testchecker.h1h2checker.quals.*;\n");
        sb.append("class Pair<A, B> {}\n");
        sb.append("class Box<T> {}\n");
        // A type argument with a recursive bound, and uses of a type variable with different
        // annotations.
        sb.append("class Other<U extends Box<U>> {}\n");
        // Type variables whose bounds refer to each other, with an annotated use, and two type
        // variables that stand in for fresh type variables of inference.
        sb.append("class Holder<T> {}\n");
        sb.append("class Input<A extends B, B extends Holder<@H1S1 A>> {\n");
        sb.append("  Holder<@H1S1 B> qualifiedB;\n");
        sb.append("}\n");
        sb.append("class Fresh<X, Y> {}\n");
        sb.append("class Uses<T> {\n");
        sb.append("  Pair<@H1S1 T, @H1S2 T> annotated;\n");
        sb.append("  Pair<? extends @H1S2 Object, ?> wildcards;\n");
        sb.append("}\n");
        for (int n : SIZES) {
            // class HolderN<A0, ..., An-1> {}
            sb.append("class Holder").append(n).append("<");
            for (int i = 0; i < n; i++) {
                sb.append(i == 0 ? "" : ", ").append("A").append(i);
            }
            sb.append("> {}\n");
            // class RecursiveN<T0 extends HolderN<@H1S1 T0, @H1S2 T1, ...>, ...> {}
            StringBuilder bound = new StringBuilder("Holder").append(n).append("<");
            for (int i = 0; i < n; i++) {
                bound.append(i == 0 ? "" : ", ")
                        .append(i % 2 == 0 ? "@H1S1 T" : "@H1S2 T")
                        .append(i);
            }
            bound.append(">");
            sb.append("class ").append(recursiveClassName(n)).append("<");
            for (int i = 0; i < n; i++) {
                sb.append(i == 0 ? "" : ", ")
                        .append("T")
                        .append(i)
                        .append(" extends ")
                        .append(bound);
            }
            sb.append("> {}\n");
        }
        return sb.toString();
    }

    /**
     * Runs a checker on {@link #source()} so that its type factory can create the types of those
     * classes.
     *
     * @throws Exception if the compiler task cannot be created
     */
    @BeforeClass
    public static void createFactory() throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        H1H2Checker checker = new H1H2Checker();
        String code = source();
        JavaFileObject file =
                new SimpleJavaFileObject(
                        URI.create("string:///SubstitutionInput.java"),
                        JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return code;
                    }
                };
        JavacTask javacTask =
                (JavacTask)
                        compiler.getTask(
                                new StringWriter(),
                                null,
                                diagnostics,
                                Arrays.asList(
                                        "-classpath",
                                        System.getProperty("java.class.path"),
                                        "-AnoJreVersionCheck",
                                        // Type-checking these classes takes time exponential
                                        // in the number of type parameters; the tests only
                                        // need their types.
                                        "-AskipDefs=^Recursive"),
                                null,
                                Collections.singletonList(file));
        javacTask.setProcessors(Collections.singletonList(checker));
        javacTask.analyze();
        for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
            Assert.assertNotEquals(
                    "unexpected error: " + d.getMessage(null), Diagnostic.Kind.ERROR, d.getKind());
        }
        factory = checker.getTypeFactory();
        task = javacTask;
    }

    /**
     * Returns the type factory.
     *
     * @return the type factory
     */
    private static AnnotatedTypeFactory factory() {
        AnnotatedTypeFactory f = factory;
        Assert.assertNotNull(f);
        return f;
    }

    /**
     * Returns the annotated type of the declaration of the class named {@code name}.
     *
     * @param name the name of a class in {@link #source()}
     * @return the annotated type of the declaration of the class
     */
    private static AnnotatedDeclaredType classType(String name) {
        JavacTask t = task;
        Assert.assertNotNull(t);
        TypeElement element = t.getElements().getTypeElement(name);
        Assert.assertNotNull(name, element);
        AnnotatedDeclaredType type = factory().getAnnotatedType(element);
        Assert.assertTrue(type.isDeclaration());
        return type;
    }

    /**
     * Returns the annotated type of the field named {@code fieldName} in class {@code Uses}.
     *
     * @param fieldName the name of a field of {@code Uses}
     * @return the annotated type of the field
     */
    private static AnnotatedDeclaredType fieldType(String fieldName) {
        return fieldType("Uses", fieldName);
    }

    /**
     * Returns the annotated type of the field named {@code fieldName} in class {@code className}.
     *
     * @param className the name of a class in {@link #source()}
     * @param fieldName the name of a field of the class
     * @return the annotated type of the field
     */
    private static AnnotatedDeclaredType fieldType(String className, String fieldName) {
        JavacTask t = task;
        Assert.assertNotNull(t);
        TypeElement uses = t.getElements().getTypeElement(className);
        for (Element member : uses.getEnclosedElements()) {
            if (member.getKind() == ElementKind.FIELD
                    && member.getSimpleName().contentEquals(fieldName)) {
                return (AnnotatedDeclaredType) factory().getAnnotatedType(member);
            }
        }
        throw new AssertionError("no field " + fieldName);
    }

    /**
     * Returns the annotation with the given simple name from the H1H2 checker.
     *
     * @param simpleName the simple name of a qualifier of the H1H2 checker
     * @return the annotation
     */
    private static AnnotationMirror qualifier(String simpleName) {
        JavacTask t = task;
        Assert.assertNotNull(t);
        TypeElement element =
                t.getElements()
                        .getTypeElement(
                                "org.checkerframework.framework.testchecker.h1h2checker.quals."
                                        + simpleName);
        Assert.assertNotNull(simpleName, element);
        return AnnotationBuilder.fromName(t.getElements(), element.getQualifiedName());
    }

    /**
     * Returns the number of distinct, by identity, annotated types reachable from {@code type}.
     *
     * @param type a type
     * @return the number of distinct annotated types reachable from {@code type}
     */
    private static int reachableTypes(AnnotatedTypeMirror type) {
        Set<AnnotatedTypeMirror> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        new AnnotatedTypeScanner<Void, Void>() {
            @Override
            protected Void scan(AnnotatedTypeMirror t, Void p) {
                if (t != null) {
                    seen.add(t);
                }
                return super.scan(t, p);
            }
        }.visit(type);
        return seen.size();
    }

    /**
     * Returns a copy of the primary annotations of {@code type}.
     *
     * @param type a type
     * @return a copy of the primary annotations of {@code type}
     */
    private static AnnotationMirrorSet annotations(AnnotatedTypeMirror type) {
        return new AnnotationMirrorSet(type.getAnnotations());
    }

    /**
     * The type of a class whose type parameters have mutually recursive, annotated bounds grows
     * linearly with the number of type parameters, and the annotated uses keep their annotations.
     */
    @Test
    public void mutuallyRecursiveAnnotatedBounds() {
        AnnotationMirror s1 = qualifier("H1S1");
        AnnotationMirror s2 = qualifier("H1S2");
        Map<Integer, Integer> sizes = new HashMap<>();
        for (int n : SIZES) {
            AnnotatedDeclaredType use = classType(recursiveClassName(n)).asUse();
            int size = reachableTypes(use);
            sizes.put(n, size);
            // The declared type, and for each type parameter its use, the bound, the lower bound,
            // the annotated use in the bounds, and its bound and lower bound.
            Assert.assertTrue(
                    "Recursive" + n + " has " + size + " reachable types", size <= 7 * n + 1);

            List<AnnotatedTypeMirror> typeArgs = use.getTypeArguments();
            for (AnnotatedTypeMirror typeArg : typeArgs) {
                AnnotatedTypeVariable typeVar = (AnnotatedTypeVariable) typeArg;
                AnnotatedDeclaredType bound = (AnnotatedDeclaredType) typeVar.getUpperBound();
                List<AnnotatedTypeMirror> boundArgs = bound.getTypeArguments();
                for (int i = 0; i < n; i++) {
                    AnnotatedTypeVariable annotatedUse = (AnnotatedTypeVariable) boundArgs.get(i);
                    AnnotationMirror expected = i % 2 == 0 ? s1 : s2;
                    Assert.assertTrue(
                            annotatedUse.getUnderlyingType().toString(),
                            annotatedUse.hasAnnotation(expected));
                    Assert.assertTrue(
                            annotatedUse.getUnderlyingType().toString(),
                            annotatedUse.getUpperBound().hasAnnotation(expected));
                    // The annotated use is a copy of the type argument: its bound shares the
                    // components of the bound of the type argument.
                    AnnotatedTypeVariable typeArgI = (AnnotatedTypeVariable) typeArgs.get(i);
                    Assert.assertNotSame(typeArgI, annotatedUse);
                    Assert.assertSame(
                            typeArgI.getUnderlyingType(), annotatedUse.getUnderlyingType());
                    AnnotatedDeclaredType useBound =
                            (AnnotatedDeclaredType) annotatedUse.getUpperBound();
                    Assert.assertNotSame(typeArgI.getUpperBound(), useBound);
                    for (int j = 0; j < n; j++) {
                        Assert.assertSame(
                                ((AnnotatedDeclaredType) typeArgI.getUpperBound())
                                        .getTypeArguments()
                                        .get(j),
                                useBound.getTypeArguments().get(j));
                    }
                }
            }
        }
        // Linear growth: going from 6 to 12 type parameters doubles the size at most.
        Assert.assertTrue(sizes.toString(), sizes.get(12) <= 2 * sizes.get(6) + 1);
    }

    /**
     * Substituting a type variable argument for differently annotated uses leaves the argument
     * unchanged and gives each use a distinct copy with its annotation, which shares the components
     * of the argument.
     */
    @Test
    public void typeVariableArgument() {
        AnnotationMirror s1 = qualifier("H1S1");
        AnnotationMirror s2 = qualifier("H1S2");
        AnnotatedTypeVariable argument =
                (AnnotatedTypeVariable) classType("Other").asUse().getTypeArguments().get(0);
        AnnotationMirrorSet argumentAnnos = annotations(argument);
        AnnotatedDeclaredType argumentBound = (AnnotatedDeclaredType) argument.getUpperBound();
        AnnotationMirrorSet argumentBoundAnnos = annotations(argumentBound);
        AnnotatedTypeMirror argumentBoundArg = argumentBound.getTypeArguments().get(0);

        AnnotatedDeclaredType type = fieldType("annotated");
        TypeVariable t = (TypeVariable) type.getTypeArguments().get(0).getUnderlyingType();
        Map<TypeVariable, AnnotatedTypeMirror> mapping = new HashMap<>();
        mapping.put(t, argument);
        AnnotatedDeclaredType result =
                (AnnotatedDeclaredType)
                        factory()
                                .getTypeVarSubstitutor()
                                .substituteWithoutCopyingTypeArguments(mapping, type);

        Assert.assertEquals(argumentAnnos, annotations(argument));
        Assert.assertSame(argumentBound, argument.getUpperBound());
        Assert.assertEquals(argumentBoundAnnos, annotations(argumentBound));

        List<AnnotationMirror> expected = new ArrayList<>(Arrays.asList(s1, s2));
        List<AnnotatedTypeMirror> resultArgs = result.getTypeArguments();
        Assert.assertNotSame(resultArgs.get(0), resultArgs.get(1));
        for (int i = 0; i < 2; i++) {
            AnnotatedTypeVariable use = (AnnotatedTypeVariable) resultArgs.get(i);
            Assert.assertNotSame(argument, use);
            Assert.assertTrue(
                    use.getUnderlyingType().toString(), use.hasAnnotation(expected.get(i)));
            AnnotatedDeclaredType useBound = (AnnotatedDeclaredType) use.getUpperBound();
            Assert.assertTrue(
                    use.getUnderlyingType().toString(), useBound.hasAnnotation(expected.get(i)));
            Assert.assertNotSame(argumentBound, useBound);
            Assert.assertSame(argumentBoundArg, useBound.getTypeArguments().get(0));
        }
    }

    /**
     * Substituting a wildcard argument for an annotated use leaves the argument unchanged and gives
     * the use a copy with its annotation.
     */
    @Test
    public void wildcardArgument() {
        AnnotationMirror s1 = qualifier("H1S1");
        AnnotationMirror s2 = qualifier("H1S2");
        AnnotatedWildcardType argument =
                (AnnotatedWildcardType) fieldType("wildcards").getTypeArguments().get(0);
        AnnotationMirrorSet argumentAnnos = annotations(argument);
        AnnotatedTypeMirror extendsBound = argument.getExtendsBound();
        AnnotationMirrorSet extendsBoundAnnos = annotations(extendsBound);
        Assert.assertTrue(
                extendsBound.getUnderlyingType().toString(), extendsBound.hasAnnotation(s2));

        AnnotatedDeclaredType type = fieldType("annotated");
        TypeVariable t = (TypeVariable) type.getTypeArguments().get(0).getUnderlyingType();
        Map<TypeVariable, AnnotatedTypeMirror> mapping = new HashMap<>();
        mapping.put(t, argument);
        AnnotatedDeclaredType result =
                (AnnotatedDeclaredType)
                        factory()
                                .getTypeVarSubstitutor()
                                .substituteWithoutCopyingTypeArguments(mapping, type);

        Assert.assertEquals(argumentAnnos, annotations(argument));
        Assert.assertSame(extendsBound, argument.getExtendsBound());
        Assert.assertEquals(extendsBoundAnnos, annotations(extendsBound));

        AnnotatedTypeMirror first = result.getTypeArguments().get(0);
        Assert.assertEquals(TypeKind.WILDCARD, first.getKind());
        Assert.assertNotSame(argument, first);
        Assert.assertTrue(first.getUnderlyingType().toString(), first.hasAnnotation(s1));
        AnnotatedTypeMirror firstExtends = ((AnnotatedWildcardType) first).getExtendsBound();
        Assert.assertNotSame(extendsBound, firstExtends);
        Assert.assertTrue(first.getUnderlyingType().toString(), firstExtends.hasAnnotation(s1));
    }

    /**
     * Substituting in the bounds of type variables that stand in for fresh type variables, as
     * inference does, gives the same result in either order: the qualified copy for {@code @H1S1 A}
     * in the bound of {@code B} refers to the fresh type variable for {@code B}, not to {@code B}.
     */
    @Test
    public void freshTypeVariablesInEitherOrder() {
        checkFreshTypeVariables(false);
        checkFreshTypeVariables(true);
    }

    /**
     * Substitutes fresh type variables {@code X} and {@code Y} for the type parameters {@code A}
     * and {@code B} of {@code Input} in the bounds of {@code X} and {@code Y}, and checks the
     * result.
     *
     * @param reversed whether to pass {@code Y} before {@code X}
     */
    private static void checkFreshTypeVariables(boolean reversed) {
        AnnotationMirror s1 = qualifier("H1S1");
        List<AnnotatedTypeMirror> input = classType("Input").getTypeArguments();
        AnnotatedTypeVariable a = (AnnotatedTypeVariable) input.get(0);
        AnnotatedTypeVariable b = (AnnotatedTypeVariable) input.get(1);
        List<AnnotatedTypeMirror> fresh = classType("Fresh").asUse().getTypeArguments();
        AnnotatedTypeVariable x = (AnnotatedTypeVariable) fresh.get(0);
        AnnotatedTypeVariable y = (AnnotatedTypeVariable) fresh.get(1);
        // As in inference, a fresh type variable starts with the bounds of its type parameter.
        x.setUpperBound(a.getUpperBound().deepCopy());
        y.setUpperBound(b.getUpperBound().deepCopy());

        Map<TypeVariable, AnnotatedTypeMirror> mapping = new HashMap<>();
        mapping.put(a.getUnderlyingType(), x);
        mapping.put(b.getUnderlyingType(), y);
        List<AnnotatedTypeMirror> freshTypeVars =
                reversed ? Arrays.asList(y, x) : Arrays.asList(x, y);
        TypeVariableSubstitutor substitutor = factory().getTypeVarSubstitutor();
        substitutor.substituteInBoundsWithoutCopyingTypeArguments(mapping, freshTypeVars);

        String order = reversed ? "Y, X: " : "X, Y: ";
        // The bound of X is Y or, if the use of B in the bound of A is annotated, a qualified
        // copy of Y.
        Assert.assertSame(order, y.getUnderlyingType(), x.getUpperBound().getUnderlyingType());
        AnnotatedTypeVariable qualifiedX =
                (AnnotatedTypeVariable)
                        ((AnnotatedDeclaredType) y.getUpperBound()).getTypeArguments().get(0);
        Assert.assertNotSame(order, x, qualifiedX);
        Assert.assertSame(order, x.getUnderlyingType(), qualifiedX.getUnderlyingType());
        Assert.assertTrue(order, qualifiedX.hasAnnotation(s1));
        AnnotatedTypeMirror qualifiedXBound = qualifiedX.getUpperBound();
        Assert.assertEquals(order, TypeKind.TYPEVAR, qualifiedXBound.getKind());
        Assert.assertSame(
                order + "the bound of @H1S1 X refers to B",
                y.getUnderlyingType(),
                qualifiedXBound.getUnderlyingType());
        Assert.assertTrue(order, qualifiedXBound.hasAnnotation(s1));

        AnnotatedDeclaredType qualifiedBField =
                (AnnotatedDeclaredType)
                        substitutor.substituteWithoutCopyingTypeArguments(
                                mapping, fieldType("Input", "qualifiedB"));
        AnnotatedTypeMirror qualifiedY = qualifiedBField.getTypeArguments().get(0);
        Assert.assertSame(order, y.getUnderlyingType(), qualifiedY.getUnderlyingType());
        Assert.assertTrue(order, qualifiedY.hasAnnotation(s1));
        Assert.assertTrue(
                order + "@H1S1 X <: @H1S1 Y",
                factory().getTypeHierarchy().isSubtype(qualifiedX, qualifiedY));
    }
}
