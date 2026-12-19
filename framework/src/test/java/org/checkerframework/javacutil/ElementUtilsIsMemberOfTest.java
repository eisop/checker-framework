package org.checkerframework.javacutil;

import com.sun.source.util.JavacTask;
import com.sun.tools.javac.api.BasicJavacTask;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Types;

import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** Tests for {@link ElementUtils#isMemberOf(Element, TypeElement)}. */
public class ElementUtilsIsMemberOfTest {

    /** The element utilities of the compilation of the test classes. */
    private static Elements elements;

    /** The javac types of the compilation of the test classes. */
    private static Types javacTypes;

    /**
     * Creates a {@link JavaFileObject} with the given class name and code.
     *
     * @param className the binary name of the top-level class, with slashes
     * @param code the Java source code
     * @return a {@link JavaFileObject} representing the source code
     */
    private static JavaFileObject source(String className, String code) {
        return new SimpleJavaFileObject(
                URI.create("string:///" + className + ".java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return code;
            }
        };
    }

    /**
     * Compiles the test classes.
     *
     * @throws Exception if Java compilation fails
     */
    @BeforeClass
    public static void compile() throws Exception {
        List<JavaFileObject> sources =
                Arrays.asList(
                        source(
                                "a/A",
                                "package a;\n"
                                        + "public class A {\n"
                                        + "    public int pubF;\n"
                                        + "    protected int protF;\n"
                                        + "    int pkgF;\n"
                                        + "    private int privF;\n"
                                        + "    public void pubM() {}\n"
                                        + "    protected void protM() {}\n"
                                        + "    void pkgM() {}\n"
                                        + "    private void privM() {}\n"
                                        + "    public static void staticM() {}\n"
                                        + "    public A() {}\n"
                                        + "    public class MemberC {}\n"
                                        + "    class PkgMemberC {}\n"
                                        + "}\n"
                                        + "class SamePkg extends A {\n"
                                        + "    int pubF;\n"
                                        + "    class MemberC {}\n"
                                        + "}\n"
                                        + "class SamePkgSub extends SamePkg {}\n"),
                        source(
                                "a/I",
                                "package a;\n"
                                        + "public interface I {\n"
                                        + "    int CONST = 1;\n"
                                        + "    default void dm() {}\n"
                                        + "    static void sm() {}\n"
                                        + "    void am();\n"
                                        + "    class IC {}\n"
                                        + "}\n"),
                        source(
                                "b/B",
                                "package b;\n"
                                        + "public class B extends a.A implements a.I {\n"
                                        + "    public void am() {}\n"
                                        + "}\n"
                                        + "class C extends B {}\n"
                                        + "interface J extends a.I {}\n"
                                        + "interface K {}\n"));
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        JavacTask task =
                (JavacTask)
                        compiler.getTask(
                                null,
                                null,
                                null,
                                Collections.singletonList("-proc:none"),
                                null,
                                sources);
        task.analyze();
        elements = task.getElements();
        javacTypes = Types.instance(((BasicJavacTask) task).getContext());
    }

    /**
     * Returns the type element with the given canonical name.
     *
     * @param name a canonical name
     * @return the type element with the given canonical name
     */
    private static TypeElement type(String name) {
        TypeElement result = elements.getTypeElement(name);
        Assert.assertNotNull(name, result);
        return result;
    }

    /**
     * Returns the member of {@code type} with the given simple name.
     *
     * @param type a class or interface
     * @param name the simple name of a member that {@code type} declares, or "<init>"
     * @return the member of {@code type} with the given simple name
     */
    private static Element member(TypeElement type, String name) {
        for (Element e : type.getEnclosedElements()) {
            if (e.getSimpleName().contentEquals(name)) {
                return e;
            }
        }
        throw new AssertionError(type + " has no member " + name);
    }

    /** Tests the access rules, hiding, interfaces, and constructors directly. */
    @Test
    public void testCases() {
        TypeElement a = type("a.A");
        TypeElement samePkg = type("a.SamePkg");
        TypeElement samePkgSub = type("a.SamePkgSub");
        TypeElement i = type("a.I");
        TypeElement b = type("b.B");
        TypeElement c = type("b.C");
        TypeElement j = type("b.J");
        TypeElement k = type("b.K");

        Assert.assertTrue(ElementUtils.isMemberOf(member(a, "privF"), a));
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "privF"), samePkg));
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "privM"), samePkg));

        Assert.assertTrue(ElementUtils.isMemberOf(member(a, "pkgF"), samePkgSub));
        Assert.assertTrue(ElementUtils.isMemberOf(member(a, "pkgM"), samePkgSub));
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "pkgF"), b));
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "pkgM"), c));
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "PkgMemberC"), b));

        Assert.assertTrue(ElementUtils.isMemberOf(member(a, "protF"), c));
        Assert.assertTrue(ElementUtils.isMemberOf(member(a, "protM"), c));
        Assert.assertTrue(ElementUtils.isMemberOf(member(a, "pubM"), c));
        Assert.assertTrue(ElementUtils.isMemberOf(member(a, "staticM"), c));
        Assert.assertTrue(ElementUtils.isMemberOf(member(a, "MemberC"), c));

        // Hidden by a field or member class of SamePkg.
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "pubF"), samePkg));
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "pubF"), samePkgSub));
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "MemberC"), samePkgSub));
        Assert.assertTrue(ElementUtils.isMemberOf(member(samePkg, "pubF"), samePkgSub));

        Assert.assertTrue(ElementUtils.isMemberOf(member(i, "CONST"), c));
        Assert.assertTrue(ElementUtils.isMemberOf(member(i, "dm"), c));
        Assert.assertTrue(ElementUtils.isMemberOf(member(i, "am"), j));
        Assert.assertTrue(ElementUtils.isMemberOf(member(i, "IC"), b));
        Assert.assertTrue(ElementUtils.isMemberOf(member(i, "sm"), i));
        Assert.assertFalse(ElementUtils.isMemberOf(member(i, "sm"), b));
        Assert.assertFalse(ElementUtils.isMemberOf(member(i, "sm"), j));

        TypeElement object = type("java.lang.Object");
        Assert.assertTrue(ElementUtils.isMemberOf(member(object, "toString"), k));
        Assert.assertTrue(ElementUtils.isMemberOf(member(object, "toString"), j));
        Assert.assertFalse(ElementUtils.isMemberOf(member(object, "clone"), k));
        Assert.assertTrue(ElementUtils.isMemberOf(member(object, "clone"), c));

        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "<init>"), a));
        Assert.assertFalse(ElementUtils.isMemberOf(member(a, "<init>"), b));
    }

    /**
     * Tests that {@link ElementUtils#isMemberOf} agrees with javac's {@code Symbol.isMemberOf} for
     * every member of the test classes and of {@code Object} other than constructors and
     * initializers, which are not members (JLS 8.2) but which javac treats as members. Some JDKs
     * give {@code Object} a static initializer.
     */
    @Test
    public void testAgreesWithJavac() {
        List<TypeElement> types = new ArrayList<>();
        for (String name :
                Arrays.asList(
                        "a.A",
                        "a.SamePkg",
                        "a.SamePkgSub",
                        "a.I",
                        "b.B",
                        "b.C",
                        "b.J",
                        "b.K",
                        "java.lang.Object")) {
            types.add(type(name));
        }
        int compared = 0;
        for (TypeElement declaring : types) {
            for (Element member : declaring.getEnclosedElements()) {
                ElementKind kind = member.getKind();
                if (kind == ElementKind.CONSTRUCTOR
                        || kind == ElementKind.STATIC_INIT
                        || kind == ElementKind.INSTANCE_INIT) {
                    continue;
                }
                for (TypeElement type : types) {
                    boolean expected =
                            ((Symbol) member).isMemberOf((Symbol.TypeSymbol) type, javacTypes);
                    Assert.assertEquals(
                            member + " of " + declaring + " in " + type,
                            expected,
                            ElementUtils.isMemberOf(member, type));
                    compared++;
                }
            }
        }
        Assert.assertTrue(compared > 100);
    }
}
