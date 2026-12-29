package org.checkerframework.framework.util;

import com.sun.source.util.JavacTask;

import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.SystemUtil;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.lang.model.element.Element;
import javax.lang.model.element.Name;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** Tests for {@link ElementUtils#getEnclosedElementsByName}. */
public class ElementUtilsEnclosedElementsByNameTest {

    /** Contains the class files for the tests that read elements from class files. */
    @Rule public final TemporaryFolder classFiles = new TemporaryFolder();

    /**
     * The members of {@code Members}. In its class file, {@code compareTo} also has a bridge method
     * and the lambda expression is a synthetic method.
     */
    private static final String MEMBERS =
            "class Base { int inherited; void overloaded(long l) {} class InheritedClass {} }\n"
                    + "class Members extends Base implements Comparable<Members> {\n"
                    + "    void overloaded() {}\n"
                    + "    int same;\n"
                    + "    Members() {}\n"
                    + "    void overloaded(int i) {}\n"
                    + "    class same {}\n"
                    + "    Runnable field = () -> {};\n"
                    + "    void same() {}\n"
                    + "    Members(int i) {}\n"
                    + "    interface Nested {}\n"
                    + "    void overloaded(String s) {}\n"
                    + "    public int compareTo(Members other) { return 0; }\n"
                    + "}\n"
                    + "enum Constants { ONE, TWO { void method() {} }; void method() {} }\n";

    /** A record with an explicit accessor, an implicit accessor, and an overload of an accessor. */
    private static final String RECORD =
            "record Rec(int x, String y) {\n"
                    + "    public int x() { return x; }\n"
                    + "    int x(int i) { return i; }\n"
                    + "}\n";

    /**
     * Tests the members of classes from source code and from class files.
     *
     * @throws IOException if a file cannot be written
     */
    @Test
    public void classMembers() throws IOException {
        for (Elements elements : fromSourceAndClassFiles(MEMBERS)) {
            assertMembers(elements, "Members", "overloaded", 3);
            assertMembers(elements, "Members", "<init>", 2);
            assertMembers(elements, "Members", "field", 1);
            assertMembers(elements, "Members", "Nested", 1);
            // A field, a method, and a class.
            assertMembers(elements, "Members", "same", 3);
            assertMembers(elements, "Members", "compareTo", 1);
            assertMembers(elements, "Members", "lambda$new$0", 0);
            assertMembers(elements, "Members", "inherited", 0);
            assertMembers(elements, "Members", "InheritedClass", 0);
            assertMembers(elements, "Members", "toString", 0);
            assertMembers(elements, "Members", "nonexistent", 0);
            assertMembers(elements, "Constants", "TWO", 1);
            assertMembers(elements, "Constants", "method", 1);
            assertMembers(elements, "Constants", "values", 1);
        }
    }

    /**
     * Tests that the result contains the members of a record, but not its record components.
     *
     * @throws IOException if a file cannot be written
     */
    @Test
    public void recordMembers() throws IOException {
        Assume.assumeTrue(SystemUtil.jreVersion >= 16);
        for (Elements elements : fromSourceAndClassFiles(RECORD)) {
            // The field, the accessor, and the overload.
            assertMembers(elements, "Rec", "x", 3);
            // The field and the implicit accessor.
            assertMembers(elements, "Rec", "y", 2);
            assertMembers(elements, "Rec", "<init>", 1);
        }
    }

    /**
     * Asserts that {@link ElementUtils#getEnclosedElementsByName} returns the enclosed elements
     * with the given name, in the same order, except record components.
     *
     * @param elements the element utilities
     * @param className the name of a class
     * @param memberName the name of a member
     * @param expectedSize the expected number of members with the name
     */
    private static void assertMembers(
            Elements elements, String className, String memberName, int expectedSize) {
        TypeElement type = elements.getTypeElement(className);
        Name name = elements.getName(memberName);
        List<Element> expected = new ArrayList<>();
        for (Element enclosed : type.getEnclosedElements()) {
            // ElementKind.RECORD_COMPONENT does not exist in Java 8.
            if (enclosed.getSimpleName().equals(name)
                    && !enclosed.getKind().name().equals("RECORD_COMPONENT")) {
                expected.add(enclosed);
            }
        }
        String message = className + "." + memberName;
        Assert.assertEquals(message, expected, ElementUtils.getEnclosedElementsByName(type, name));
        Assert.assertEquals(message, expectedSize, expected.size());
    }

    /**
     * Compiles the given code, and returns the element utilities of a compilation that has it as
     * source code and of one that reads its class files.
     *
     * @param code the source code
     * @return the element utilities for the source code and for the class files
     * @throws IOException if a file cannot be written
     */
    private List<Elements> fromSourceAndClassFiles(String code) throws IOException {
        String directory = classFiles.getRoot().getPath();
        JavacTask fromSource = task(code);
        fromSource.analyze();
        Assert.assertTrue(task(code, "-d", directory).call());
        JavacTask fromClassFiles = task("class Client {}", "-classpath", directory);
        fromClassFiles.analyze();
        return Arrays.asList(fromSource.getElements(), fromClassFiles.getElements());
    }

    /**
     * Creates a compilation task without annotation processing.
     *
     * @param code the source code
     * @param options additional options
     * @return a compilation task
     */
    private static JavacTask task(String code, String... options) {
        JavaFileObject source =
                new SimpleJavaFileObject(
                        URI.create("string:///Test.java"), JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return code;
                    }
                };
        List<String> allOptions = new ArrayList<>(Arrays.asList(options));
        allOptions.add("-proc:none");
        return (JavacTask)
                ToolProvider.getSystemJavaCompiler()
                        .getTask(
                                null,
                                null,
                                null,
                                allOptions,
                                null,
                                Collections.singletonList(source));
    }
}
