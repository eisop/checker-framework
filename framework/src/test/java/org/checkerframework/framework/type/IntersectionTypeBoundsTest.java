package org.checkerframework.framework.type;

import com.sun.source.util.JavacTask;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.testchecker.h1h2checker.H1H2Checker;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.TypesUtils;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.StringWriter;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Tests the annotations of the bounds of intersection types such as {@code B & Named}, for a type
 * variable {@code B}. Every operation has the same result whether the bounds, which are created
 * lazily, exist before the operation or not.
 */
public class IntersectionTypeBoundsTest {

    /** The names of the type parameters of the class {@code Vars}, see {@link #SOURCE}. */
    private static final List<String> TYPE_VARIABLES =
            Collections.unmodifiableList(
                    Arrays.asList("Plain", "Top", "S1", "S2", "Bot", "Nested", "Nested2"));

    /** The source code of the classes that the tests look at. */
    private static final String SOURCE =
            "import org.checkerframework.framework.testchecker.h1h2checker.quals.*;\n"
                    + "interface Named {}\n"
                    + "class Vars<Plain,"
                    + " Top extends @H1Top @H2Top Object,"
                    + " S1 extends @H1S1 @H2S1 Object,"
                    + " S2 extends @H1S2 @H2S2 Object,"
                    + " Bot extends @H1Bot @H2Bot Object,"
                    + " Nested extends Top,"
                    + " Nested2 extends Nested> {}\n";

    /** The type factory of the checker that compiled {@link #SOURCE}. */
    private static @Nullable AnnotatedTypeFactory factory;

    /** The compiler task, for looking up elements. */
    private static @Nullable JavacTask task;

    /**
     * Runs a checker on {@link #SOURCE} so that its type factory can create the types.
     *
     * @throws Exception if the compiler task cannot be created
     */
    @BeforeClass
    public static void createFactory() throws Exception {
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        H1H2Checker checker = new H1H2Checker();
        JavaFileObject file =
                new SimpleJavaFileObject(
                        URI.create("string:///IntersectionInput.java"),
                        JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return SOURCE;
                    }
                };
        JavacTask javacTask =
                (JavacTask)
                        ToolProvider.getSystemJavaCompiler()
                                .getTask(
                                        new StringWriter(),
                                        null,
                                        diagnostics,
                                        Arrays.asList(
                                                "-classpath",
                                                System.getProperty("java.class.path"),
                                                "-AnoJreVersionCheck",
                                                // @H2S1 is not permitted on an upper bound.
                                                "-AignoreTargetLocations"),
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
     * Returns the element of the type with the given name.
     *
     * @param name the fully-qualified name of a type
     * @return the element of the type
     */
    private static TypeElement element(String name) {
        JavacTask t = task;
        Assert.assertNotNull(t);
        TypeElement element = t.getElements().getTypeElement(name);
        Assert.assertNotNull(name, element);
        return element;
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
        String name = "org.checkerframework.framework.testchecker.h1h2checker.quals." + simpleName;
        return AnnotationBuilder.fromName(t.getElements(), element(name).getQualifiedName());
    }

    /**
     * Returns the Java type of a use of a type parameter of {@code Vars}.
     *
     * @param typeVariable the name of the type parameter
     * @return the type of a use of the type parameter
     */
    private static TypeMirror typeVariable(String typeVariable) {
        return element("Vars")
                .getTypeParameters()
                .get(TYPE_VARIABLES.indexOf(typeVariable))
                .asType();
    }

    /**
     * Returns a new annotated type for the intersection of a type parameter of {@code Vars} and
     * {@code Named}. Its bounds have not been created.
     *
     * @param typeVariable the name of the type parameter
     * @return the intersection type
     */
    private static AnnotatedIntersectionType intersection(String typeVariable) {
        TypeMirror glb =
                TypesUtils.greatestLowerBound(
                        typeVariable(typeVariable),
                        element("Named").asType(),
                        factory().getProcessingEnv());
        Assert.assertEquals(TypeKind.INTERSECTION, glb.getKind());
        AnnotatedIntersectionType result =
                (AnnotatedIntersectionType) AnnotatedTypeMirror.createType(glb, factory(), false);
        Assert.assertNull(result.bounds);
        return result;
    }

    /**
     * Returns the bound of {@code type} that is a type variable.
     *
     * @param type an intersection type
     * @return the bound that is a type variable
     */
    private static AnnotatedTypeVariable typeVariableBound(AnnotatedIntersectionType type) {
        for (AnnotatedTypeMirror bound : type.getBounds()) {
            if (bound.getKind() == TypeKind.TYPEVAR) {
                return (AnnotatedTypeVariable) bound;
            }
        }
        throw new AssertionError("no type variable among the bounds of " + type);
    }

    /**
     * Returns the bound of {@code type} that is not a type variable.
     *
     * @param type an intersection type
     * @return the bound that is not a type variable
     */
    private static AnnotatedTypeMirror declaredBound(AnnotatedIntersectionType type) {
        for (AnnotatedTypeMirror bound : type.getBounds()) {
            if (bound.getKind() != TypeKind.TYPEVAR) {
                return bound;
            }
        }
        throw new AssertionError("no declared type among the bounds of " + type);
    }

    /**
     * Returns the primary annotations of {@code type} and of its bounds, and those of the bounds of
     * the type variable.
     *
     * @param type an intersection type
     * @return the annotations
     */
    private static List<AnnotationMirrorSet> allAnnotations(AnnotatedIntersectionType type) {
        AnnotatedTypeVariable typeVar = typeVariableBound(type);
        List<AnnotationMirrorSet> result = new ArrayList<>();
        for (AnnotatedTypeMirror t :
                Arrays.asList(
                        type,
                        declaredBound(type),
                        typeVar,
                        typeVar.getUpperBound(),
                        typeVar.getLowerBound())) {
            result.add(new AnnotationMirrorSet(t.getAnnotations()));
        }
        return result;
    }

    /**
     * Applies {@code operation} to two new intersection types, one whose bounds exist and one whose
     * bounds do not, and checks that the results are the same.
     *
     * <p>The bounds of the type variable do not exist in either case: if they are created after an
     * annotation was added to the type variable, they do not get the annotations that are written
     * on its declaration, see {@link ElementAnnotationApplier#annotateTypeVariableUse}.
     *
     * @param typeVariable the name of a type parameter of {@code Vars}
     * @param operation the operation
     * @return the result for the intersection type whose bounds did not exist
     */
    private static AnnotatedIntersectionType inBothOrders(
            String typeVariable, Consumer<AnnotatedIntersectionType> operation) {
        AnnotatedIntersectionType boundsFirst = intersection(typeVariable);
        Assert.assertEquals(2, boundsFirst.getBounds().size());
        operation.accept(boundsFirst);
        AnnotatedIntersectionType operationFirst = intersection(typeVariable);
        operation.accept(operationFirst);
        Assert.assertEquals(
                typeVariable, allAnnotations(boundsFirst), allAnnotations(operationFirst));
        return operationFirst;
    }

    /**
     * Returns a set of annotations.
     *
     * @param simpleNames the simple names of qualifiers of the H1H2 checker
     * @return the annotations
     */
    private static AnnotationMirrorSet qualifiers(String... simpleNames) {
        AnnotationMirrorSet result = new AnnotationMirrorSet();
        for (String simpleName : simpleNames) {
            result.add(qualifier(simpleName));
        }
        return result;
    }

    /**
     * Checks {@link AnnotatedIntersectionType#restrictBounds} for the annotations {@code @H1S1} and
     * {@code @H2S1}: the type variable gets no primary annotation, its lower bound does not change,
     * and its upper bound has the given annotations.
     *
     * @param typeVariable the name of a type parameter of {@code Vars}
     * @param upperBound the simple names of the expected annotations of the upper bound
     */
    private static void checkRestrictBounds(String typeVariable, String... upperBound) {
        AnnotationMirrorSet annos = qualifiers("H1S1", "H2S1");
        AnnotatedIntersectionType type = inBothOrders(typeVariable, t -> t.restrictBounds(annos));
        AnnotatedTypeVariable typeVar = typeVariableBound(type);
        AnnotatedTypeVariable unchanged = typeVariableBound(intersection(typeVariable));

        // The bounds of the type variable exist, too.
        AnnotatedIntersectionType allBoundsFirst = intersection(typeVariable);
        Assert.assertNotNull(typeVariableBound(allBoundsFirst).getUpperBound());
        allBoundsFirst.restrictBounds(annos);
        Assert.assertEquals(typeVariable, allAnnotations(allBoundsFirst), allAnnotations(type));

        Assert.assertEquals(annos, type.getAnnotations());
        Assert.assertEquals(annos, declaredBound(type).getAnnotations());
        Assert.assertTrue(typeVariable, typeVar.getAnnotations().isEmpty());
        Assert.assertEquals(
                typeVariable,
                unchanged.getLowerBound().getAnnotations(),
                typeVar.getLowerBound().getAnnotations());
        Assert.assertEquals(
                typeVariable, qualifiers(upperBound), typeVar.getUpperBound().getAnnotations());

        // Copies have the same annotations.
        Assert.assertEquals(allAnnotations(type), allAnnotations(type.deepCopy()));
        Assert.assertEquals(allAnnotations(type), allAnnotations(type.shallowCopy()));

        // Restricting one hierarchy after the other has the same result.
        AnnotatedIntersectionType separately =
                inBothOrders(
                        typeVariable,
                        t -> {
                            for (AnnotationMirror anno : annos) {
                                t.restrictBounds(Collections.singletonList(anno));
                            }
                        });
        Assert.assertEquals(allAnnotations(type), allAnnotations(separately));
    }

    /** An upper bound that is not within the annotations is restricted. */
    @Test
    public void restrictBoundsOfTypeVariable() {
        checkRestrictBounds("Plain", "H1S1", "H2S1");
        checkRestrictBounds("Top", "H1S1", "H2S1");
        checkRestrictBounds("S1", "H1S1", "H2S1");
        checkRestrictBounds("S2", "H1S1", "H2S1");
        checkRestrictBounds("Bot", "H1Bot", "H2Bot");
    }

    /** A type variable that is the upper bound of the type variable gets no annotation, either. */
    @Test
    public void restrictBoundsOfNestedTypeVariable() {
        AnnotationMirrorSet annos = qualifiers("H1S1", "H2S1");
        for (String typeVariable : Arrays.asList("Nested", "Nested2")) {
            AnnotatedIntersectionType type =
                    inBothOrders(typeVariable, t -> t.restrictBounds(annos));
            AnnotatedTypeMirror bound = typeVariableBound(type);
            int typeVariables = 0;
            while (bound.getKind() == TypeKind.TYPEVAR) {
                Assert.assertTrue(typeVariable, bound.getAnnotations().isEmpty());
                bound = ((AnnotatedTypeVariable) bound).getUpperBound();
                typeVariables++;
            }
            Assert.assertEquals(typeVariable.equals("Nested") ? 2 : 3, typeVariables);
            Assert.assertEquals(typeVariable, annos, bound.getAnnotations());
        }
    }

    /** The annotation of a type variable use is replaced, which changes both of its bounds. */
    @Test
    public void restrictBoundsOfAnnotatedTypeVariable() {
        AnnotationMirror top = qualifier("H1Top");
        AnnotationMirror s1 = qualifier("H1S1");
        for (String typeVariable : TYPE_VARIABLES) {
            AnnotatedIntersectionType type = intersection(typeVariable);
            typeVariableBound(type).replaceAnnotation(top);
            type.restrictBounds(Collections.singletonList(s1));
            AnnotatedTypeVariable typeVar = typeVariableBound(type);
            Assert.assertTrue(typeVariable, type.hasAnnotation(s1));
            Assert.assertTrue(typeVariable, typeVar.hasAnnotation(s1));
            Assert.assertTrue(typeVariable, typeVar.getUpperBound().hasAnnotation(s1));
            Assert.assertTrue(typeVariable, typeVar.getLowerBound().hasAnnotation(s1));
        }
    }

    /** An annotation that is added, rather than restricting the bounds, is added to every bound. */
    @Test
    public void addAnnotation() {
        AnnotationMirror s1 = qualifier("H1S1");
        AnnotationMirror s2 = qualifier("H1S2");
        for (String typeVariable : TYPE_VARIABLES) {
            List<AnnotatedIntersectionType> types =
                    Arrays.asList(
                            inBothOrders(typeVariable, t -> t.addAnnotation(s1)),
                            inBothOrders(
                                    typeVariable,
                                    t -> {
                                        t.restrictBounds(Collections.singletonList(s2));
                                        t.replaceAnnotation(s1);
                                    }));
            for (AnnotatedIntersectionType type : types) {
                AnnotatedTypeVariable typeVar = typeVariableBound(type);
                Assert.assertTrue(typeVariable, declaredBound(type).hasAnnotation(s1));
                Assert.assertTrue(typeVariable, typeVar.hasAnnotation(s1));
                Assert.assertTrue(typeVariable, typeVar.getUpperBound().hasAnnotation(s1));
                Assert.assertTrue(typeVariable, typeVar.getLowerBound().hasAnnotation(s1));
            }
        }
    }

    /** An annotation in one hierarchy does not affect a restriction in the other hierarchy. */
    @Test
    public void addAnnotationInOtherHierarchy() {
        AnnotationMirror h1 = qualifier("H1S1");
        AnnotationMirror h2 = qualifier("H2S1");
        for (String typeVariable : TYPE_VARIABLES) {
            AnnotatedIntersectionType restrictedFirst =
                    inBothOrders(
                            typeVariable,
                            t -> {
                                t.restrictBounds(Collections.singletonList(h1));
                                t.addAnnotation(h2);
                            });
            AnnotatedIntersectionType addedFirst =
                    inBothOrders(
                            typeVariable,
                            t -> {
                                t.addAnnotation(h2);
                                t.restrictBounds(Collections.singletonList(h1));
                            });
            for (AnnotatedIntersectionType type : Arrays.asList(restrictedFirst, addedFirst)) {
                AnnotatedTypeVariable typeVar = typeVariableBound(type);
                Assert.assertFalse(typeVariable, typeVar.hasAnnotationInHierarchy(h1));
                Assert.assertTrue(typeVariable, typeVar.hasAnnotation(h2));
            }
        }
    }

    /** The bounds of a copy are the same whether they are created before or after copying. */
    @Test
    public void copies() {
        AnnotationMirror s1 = qualifier("H1S1");
        for (String typeVariable : TYPE_VARIABLES) {
            AnnotatedIntersectionType original =
                    inBothOrders(typeVariable, t -> t.addAnnotation(s1));
            for (boolean deep : new boolean[] {true, false}) {
                AnnotatedIntersectionType notCreated = intersection(typeVariable);
                notCreated.addAnnotation(s1);
                AnnotatedIntersectionType copy =
                        deep ? notCreated.deepCopy() : notCreated.shallowCopy();
                Assert.assertNull(notCreated.bounds);
                Assert.assertEquals(allAnnotations(original), allAnnotations(copy));
            }
        }
    }

    /** Summarizing the bounds does not add an annotation to a type variable. */
    @Test
    public void summarizeBounds() {
        AnnotationMirrorSet annos = qualifiers("H1S1", "H2S1");
        for (String typeVariable : TYPE_VARIABLES) {
            AnnotatedIntersectionType type =
                    inBothOrders(
                            typeVariable,
                            t -> {
                                t.restrictBounds(annos);
                                t.summarizeBounds();
                            });
            Assert.assertEquals(annos, type.getAnnotations());
            Assert.assertTrue(typeVariable, typeVariableBound(type).getAnnotations().isEmpty());
        }
    }
}
