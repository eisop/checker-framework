package org.checkerframework.framework.type;

import com.sun.source.tree.CatchTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.testchecker.h1h2checker.H1H2Checker;
import org.checkerframework.framework.testchecker.h1h2checker.quals.H1S1;
import org.checkerframework.framework.testchecker.h1h2checker.quals.H1S2;
import org.checkerframework.framework.testchecker.h1h2checker.quals.H1Top;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNullType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedUnionType;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.StringWriter;
import java.lang.annotation.Annotation;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Tests {@link StructuralEqualityComparer} on the null type and on union types. Each comparison
 * uses a fresh history, so that no cached result decides it.
 *
 * <p>The null type is the lower bound of a type variable or wildcard without one: such a bound
 * differs from any other lower bound in both operand orders, for wildcards and for captured type
 * variables, and two null types are equal if their qualifiers are.
 *
 * <p>The alternatives of two union types are compared by class. All union types in these tests,
 * except in {@link #unionsWithDifferentPrimaryAnnotationsDiffer}, have the same primary annotation,
 * so that the alternatives decide the result. Two further tests check that the alternatives of a
 * union type follow its primary annotation.
 */
public class StructuralEqualityComparerTest {

    /** The source code of the class whose fields the tests compare. */
    private static final String SOURCE =
            "import java.util.List;\n"
                    + "class Fields {\n"
                    + "  List<? super String> a;\n"
                    + "  List<?> b;\n"
                    + "  List<?> c;\n"
                    + "  void e1e2() { try { } catch (E1 | E2 e) { } }\n"
                    + "  void e2e1() { try { } catch (E2 | E1 e) { } }\n"
                    + "  void e1e3() { try { } catch (E1 | E3 e) { } }\n"
                    + "  void e1e2e3() { try { } catch (E1 | E2 | E3 e) { } }\n"
                    + "}\n"
                    + "class E1 extends RuntimeException { }\n"
                    + "class E2 extends RuntimeException { }\n"
                    + "class E3 extends RuntimeException { }\n";

    /** The type factory of the checker that compiled {@link #SOURCE}. */
    private static @Nullable AnnotatedTypeFactory factory;

    /** The compiler task, for looking up elements. */
    private static @Nullable JavacTask task;

    /**
     * Runs a checker on {@link #SOURCE} so that its type factory can create the types of its
     * fields.
     *
     * @throws Exception if the compiler task cannot be created
     */
    @BeforeClass
    public static void createFactory() throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        H1H2Checker checker = new H1H2Checker();
        JavaFileObject file =
                new SimpleJavaFileObject(
                        URI.create("string:///Fields.java"), JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return SOURCE;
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
                                        "-AnoJreVersionCheck"),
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
     * Returns the annotated type of the field named {@code fieldName} of {@code Fields}.
     *
     * @param fieldName the name of a field of {@code Fields}
     * @return the annotated type of the field
     */
    private static AnnotatedDeclaredType fieldType(String fieldName) {
        JavacTask t = task;
        Assert.assertNotNull(t);
        TypeElement fields = t.getElements().getTypeElement("Fields");
        Assert.assertNotNull(fields);
        for (Element member : fields.getEnclosedElements()) {
            if (member.getKind() == ElementKind.FIELD
                    && member.getSimpleName().contentEquals(fieldName)) {
                return (AnnotatedDeclaredType) factory().getAnnotatedType(member);
            }
        }
        throw new AssertionError("no field " + fieldName);
    }

    /**
     * Returns the type argument of the type of the field named {@code fieldName}.
     *
     * @param fieldName the name of a field of {@code Fields}
     * @return the wildcard type argument of the type of the field
     */
    private static AnnotatedTypeMirror wildcardArgument(String fieldName) {
        AnnotatedTypeMirror arg = fieldType(fieldName).getTypeArguments().get(0);
        Assert.assertEquals(TypeKind.WILDCARD, arg.getKind());
        return arg;
    }

    /**
     * Returns the type argument of the capture of the type of the field named {@code fieldName}.
     *
     * @param fieldName the name of a field of {@code Fields}
     * @return the captured type variable that is the type argument of the captured type
     */
    private static AnnotatedTypeMirror capturedArgument(String fieldName) {
        AnnotatedDeclaredType captured =
                (AnnotatedDeclaredType) factory().applyCaptureConversion(fieldType(fieldName));
        AnnotatedTypeMirror arg = captured.getTypeArguments().get(0);
        Assert.assertEquals(TypeKind.TYPEVAR, arg.getKind());
        return arg;
    }

    /**
     * Returns the annotation of the given class.
     *
     * @param annotationClass a qualifier of the H1H2 checker
     * @return the annotation
     */
    private static AnnotationMirror qualifier(Class<? extends Annotation> annotationClass) {
        return AnnotationBuilder.fromClass(factory().getElementUtils(), annotationClass);
    }

    /**
     * Returns a null type with the given qualifier of the H1 hierarchy.
     *
     * @param annotationClass a qualifier of the H1 hierarchy
     * @return a new null type with that qualifier
     */
    private static AnnotatedNullType nullType(Class<? extends Annotation> annotationClass) {
        AnnotationMirrorSet annos = new AnnotationMirrorSet();
        annos.add(qualifier(annotationClass));
        return factory().getAnnotatedNullType(annos);
    }

    /**
     * Returns the type of the multi-catch parameter in the method named {@code methodName}, with
     * the given qualifiers on its alternatives. Its primary annotation is the least upper bound of
     * the qualifiers.
     *
     * @param methodName the name of a method of {@code Fields}
     * @param alternativeClasses for each alternative, in the order in the source code, a qualifier
     *     of the H1 hierarchy
     * @return a new union type with those qualifiers
     */
    @SafeVarargs
    private static AnnotatedUnionType unionType(
            String methodName, Class<? extends Annotation>... alternativeClasses) {
        JavacTask t = task;
        Assert.assertNotNull(t);
        AtomicReference<@Nullable TypeMirror> parameterType = new AtomicReference<>();
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitMethod(MethodTree tree, Void unused) {
                return tree.getName().contentEquals(methodName)
                        ? super.visitMethod(tree, unused)
                        : null;
            }

            @Override
            public Void visitCatch(CatchTree tree, Void unused) {
                parameterType.set(TreeUtils.typeOf(tree.getParameter().getType()));
                return super.visitCatch(tree, unused);
            }
        }.scan(Trees.instance(t).getTree(t.getElements().getTypeElement("Fields")), null);
        TypeMirror type = parameterType.get();
        Assert.assertNotNull("no multi-catch parameter in " + methodName, type);

        AnnotatedUnionType result =
                (AnnotatedUnionType) AnnotatedTypeMirror.createType(type, factory(), false);
        List<AnnotatedDeclaredType> alternatives = result.getAlternatives();
        Assert.assertEquals(alternativeClasses.length, alternatives.size());
        QualifierHierarchy qualHierarchy = factory().getQualifierHierarchy();
        AnnotationMirror primary = qualifier(alternativeClasses[0]);
        TypeMirror javaLub = alternatives.get(0).getUnderlyingType();
        for (int i = 0; i < alternativeClasses.length; i++) {
            AnnotationMirror qual = qualifier(alternativeClasses[i]);
            alternatives.get(i).addAnnotation(qual);
            primary = qualHierarchy.leastUpperBoundQualifiersOnly(primary, qual);
            javaLub =
                    TypesUtils.leastUpperBound(
                            javaLub,
                            alternatives.get(i).getUnderlyingType(),
                            factory().getProcessingEnv());
        }
        result.addAnnotation(primary);
        // javac considers two type arguments that are union types to be the same type only if their
        // least upper bounds are, so only such union types are compared.
        Assert.assertEquals("java.lang.RuntimeException", javaLub.toString());
        return result;
    }

    /**
     * Asserts that the two union types have the primary annotation {@code @H1Top}, and that
     * comparing them in either order gives {@code expected}.
     *
     * @param expected whether the types are equal
     * @param type1 a union type
     * @param type2 a union type
     */
    private static void assertUnionsEqual(
            boolean expected, AnnotatedUnionType type1, AnnotatedUnionType type2) {
        Assert.assertTrue(type1.hasAnnotation(H1Top.class));
        Assert.assertTrue(type2.hasAnnotation(H1Top.class));
        Assert.assertEquals(type1 + " and " + type2, expected, areEqual(type1, type2));
        Assert.assertEquals(type2 + " and " + type1, expected, areEqual(type2, type1));
    }

    /**
     * Returns the union type {@code @H1S1 E1 | @H1Top E2}, with which the tests compare others.
     *
     * @return the union type {@code @H1S1 E1 | @H1Top E2}
     */
    private static AnnotatedUnionType s1E1TopE2() {
        return unionType("e1e2", H1S1.class, H1Top.class);
    }

    /**
     * Returns true if the two types are equal in the H1 hierarchy, compared with a fresh history.
     *
     * @param type1 a type
     * @param type2 a type
     * @return true if the two types are equal in the H1 hierarchy
     */
    private static boolean areEqual(AnnotatedTypeMirror type1, AnnotatedTypeMirror type2) {
        return new StructuralEqualityComparer(new StructuralEqualityVisitHistory())
                .areEqualInHierarchy(type1, type2, qualifier(H1Top.class));
    }

    /** A {@code ? super} wildcard differs from a wildcard without a lower bound. */
    @Test
    public void superWildcardDiffersFromUnboundedWildcard() {
        Assert.assertFalse(areEqual(wildcardArgument("a"), wildcardArgument("b")));
    }

    /** A wildcard without a lower bound differs from a {@code ? super} wildcard. */
    @Test
    public void unboundedWildcardDiffersFromSuperWildcard() {
        Assert.assertFalse(areEqual(wildcardArgument("b"), wildcardArgument("a")));
    }

    /** Two wildcards without a lower bound are equal. */
    @Test
    public void unboundedWildcardsAreEqual() {
        Assert.assertTrue(areEqual(wildcardArgument("b"), wildcardArgument("c")));
    }

    /** The capture of a {@code ? super} wildcard differs from one without a lower bound. */
    @Test
    public void superCaptureDiffersFromUnboundedCapture() {
        Assert.assertFalse(areEqual(capturedArgument("a"), capturedArgument("b")));
    }

    /** The capture of a wildcard without a lower bound differs from that of a {@code ? super}. */
    @Test
    public void unboundedCaptureDiffersFromSuperCapture() {
        Assert.assertFalse(areEqual(capturedArgument("b"), capturedArgument("a")));
    }

    /** Two null types are equal if their qualifiers are. */
    @Test
    public void nullTypesCompareQualifiers() {
        Assert.assertTrue(areEqual(nullType(H1S1.class), nullType(H1S1.class)));
        Assert.assertFalse(areEqual(nullType(H1S1.class), nullType(H1S2.class)));
    }

    /** A combination of kinds that is not handled, other than with the null type, is a bug. */
    @Test
    public void otherKindCombinationsThrow() {
        AnnotatedTypeMirror declared = fieldType("b");
        AnnotatedTypeMirror wildcard = wildcardArgument("b");
        Assert.assertThrows(BugInCF.class, () -> areEqual(declared, wildcard));
    }

    /** Two union types with the same alternatives and qualifiers are equal. */
    @Test
    public void sameUnionsAreEqual() {
        assertUnionsEqual(true, s1E1TopE2(), s1E1TopE2());
    }

    /** The order of the alternatives does not matter. */
    @Test
    public void reorderedUnionsAreEqual() {
        assertUnionsEqual(true, s1E1TopE2(), unionType("e2e1", H1Top.class, H1S1.class));
    }

    /** The qualifiers are compared by class, not as a collection. */
    @Test
    public void unionsWithSwappedQualifiersDiffer() {
        assertUnionsEqual(false, s1E1TopE2(), unionType("e1e2", H1Top.class, H1S1.class));
        // The same qualifiers at the same positions, but on different classes.
        assertUnionsEqual(false, s1E1TopE2(), unionType("e2e1", H1S1.class, H1Top.class));
    }

    /** An additional alternative with the primary annotation of the other type does not matter. */
    @Test
    public void additionalAlternativeWithPrimaryAnnotationIsEqual() {
        assertUnionsEqual(
                true, s1E1TopE2(), unionType("e1e2e3", H1S1.class, H1Top.class, H1Top.class));
    }

    /** An additional alternative with another qualifier than the other type matters. */
    @Test
    public void additionalAlternativeWithOtherAnnotationDiffers() {
        assertUnionsEqual(
                false, s1E1TopE2(), unionType("e1e2e3", H1S1.class, H1Top.class, H1S1.class));
    }

    /** Each type can have an alternative that the other does not have. */
    @Test
    public void unmatchedAlternativesOnBothSides() {
        assertUnionsEqual(true, s1E1TopE2(), unionType("e1e3", H1S1.class, H1Top.class));
        // E3 has @H1S1, but the other type has the primary annotation @H1Top.
        assertUnionsEqual(false, s1E1TopE2(), unionType("e1e3", H1Top.class, H1S1.class));
    }

    /** Two union types with different primary annotations differ. */
    @Test
    public void unionsWithDifferentPrimaryAnnotationsDiffer() {
        AnnotatedUnionType s1 = unionType("e1e2", H1S1.class, H1S1.class);
        AnnotatedUnionType s2 = unionType("e1e2", H1S2.class, H1S2.class);
        Assert.assertTrue(areEqual(s1, unionType("e2e1", H1S1.class, H1S1.class)));
        Assert.assertFalse(areEqual(s1, s2));
        Assert.assertFalse(areEqual(s2, s1));
    }

    /**
     * Asserts that the alternatives of {@code type} have exactly the given qualifiers of the H1
     * hierarchy.
     *
     * @param type a union type
     * @param alternativeClasses for each alternative, a qualifier of the H1 hierarchy, or null if
     *     it has none
     */
    @SafeVarargs
    private static void assertAlternatives(
            AnnotatedUnionType type, @Nullable Class<? extends Annotation>... alternativeClasses) {
        Assert.assertEquals(alternativeClasses.length, type.getAlternatives().size());
        for (int i = 0; i < alternativeClasses.length; i++) {
            Class<? extends Annotation> expected = alternativeClasses[i];
            AnnotationMirror actual =
                    type.getAlternatives().get(i).getAnnotationInHierarchy(qualifier(H1Top.class));
            Assert.assertEquals(
                    type.toString(),
                    String.valueOf(expected == null ? null : qualifier(expected)),
                    String.valueOf(actual));
        }
    }

    /**
     * Changing the primary annotation of a union type changes the annotations of its alternatives,
     * also if they differ from the primary annotation. Adding one only applies to an alternative
     * without an annotation.
     */
    @Test
    public void unionAnnotationsApplyToAlternatives() {
        AnnotatedUnionType replaced = unionType("e1e2", H1S1.class, H1S2.class);
        replaced.replaceAnnotation(qualifier(H1S1.class));
        assertAlternatives(replaced, H1S1.class, H1S1.class);

        AnnotatedUnionType removed = unionType("e1e2", H1S1.class, H1S2.class);
        Assert.assertTrue(removed.removeAnnotationInHierarchy(qualifier(H1S1.class)));
        assertAlternatives(removed, null, null);
        removed.addAnnotation(qualifier(H1S2.class));
        assertAlternatives(removed, H1S2.class, H1S2.class);

        AnnotatedUnionType removedOne = unionType("e1e2", H1S1.class, H1S2.class);
        removedOne.removeAnnotation(qualifier(H1S1.class));
        assertAlternatives(removedOne, null, H1S2.class);
        removedOne.addMissingAnnotation(qualifier(H1Top.class));
        assertAlternatives(removedOne, null, H1S2.class);

        AnnotatedUnionType cleared = unionType("e1e2", H1S1.class, H1S2.class);
        cleared.clearAnnotations();
        assertAlternatives(cleared, null, null);
    }

    /** A shallow copy of a union type does not share the annotations of the alternatives. */
    @Test
    public void shallowCopyOfUnionHasOwnAlternatives() {
        AnnotatedUnionType original = unionType("e1e2", H1S1.class, H1S2.class);
        AnnotatedUnionType copy = original.shallowCopy(true);
        assertAlternatives(copy, H1S1.class, H1S2.class);
        copy.replaceAnnotation(qualifier(H1S1.class));
        assertAlternatives(copy, H1S1.class, H1S1.class);
        assertAlternatives(original, H1S1.class, H1S2.class);
    }

    /** Alternatives that are created after the union type was annotated have its annotation. */
    @Test
    public void lazyAlternativesHavePrimaryAnnotation() {
        TypeMirror javaType = unionType("e1e2", H1S1.class, H1S2.class).getUnderlyingType();
        AnnotatedUnionType type =
                (AnnotatedUnionType) AnnotatedTypeMirror.createType(javaType, factory(), false);
        type.addAnnotation(qualifier(H1S1.class));
        AnnotatedUnionType copy = type.shallowCopy(true);
        assertAlternatives(type, H1S1.class, H1S1.class);
        assertAlternatives(copy, H1S1.class, H1S1.class);
    }

    /**
     * Viewing a union type as a supertype gives the least upper bound of the qualifiers of its
     * alternatives, and does not change the union type.
     */
    @Test
    public void asSuperOfUnionKeepsAlternatives() {
        AnnotatedUnionType union = unionType("e1e2", H1S1.class, H1S2.class);
        AnnotatedTypeMirror runtimeException =
                factory()
                        .getAnnotatedType(
                                factory()
                                        .getElementUtils()
                                        .getTypeElement("java.lang.RuntimeException"));
        AnnotatedTypeMirror asSuper = AnnotatedTypes.asSuper(factory(), union, runtimeException);
        Assert.assertTrue(asSuper.hasAnnotation(H1Top.class));
        assertAlternatives(union, H1S1.class, H1S2.class);
    }
}
