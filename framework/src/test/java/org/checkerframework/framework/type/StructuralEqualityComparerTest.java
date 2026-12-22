package org.checkerframework.framework.type;

import com.sun.source.util.JavacTask;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.testchecker.h1h2checker.H1H2Checker;
import org.checkerframework.framework.testchecker.h1h2checker.quals.H1S1;
import org.checkerframework.framework.testchecker.h1h2checker.quals.H1S2;
import org.checkerframework.framework.testchecker.h1h2checker.quals.H1Top;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNullType;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.StringWriter;
import java.lang.annotation.Annotation;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Tests {@link StructuralEqualityComparer} on the null type, which is the lower bound of a type
 * variable or wildcard without one: such a bound differs from any other lower bound in both operand
 * orders, for wildcards and for captured type variables, and two null types are equal if their
 * qualifiers are. Each comparison uses a fresh history, so that no cached result decides it.
 */
public class StructuralEqualityComparerTest {

    /** The source code of the class whose fields the tests compare. */
    private static final String SOURCE =
            "import java.util.List;\n"
                    + "class Fields {\n"
                    + "  List<? super String> a;\n"
                    + "  List<?> b;\n"
                    + "  List<?> c;\n"
                    + "}\n";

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
}
