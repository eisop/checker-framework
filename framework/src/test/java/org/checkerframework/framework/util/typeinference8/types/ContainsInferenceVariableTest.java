package org.checkerframework.framework.util.typeinference8.types;

import com.sun.source.util.JavacTask;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.net.URI;
import java.util.Collections;
import java.util.List;

import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Tests for {@link ContainsInferenceVariable#hasAnyTypeVariable(java.util.Collection,
 * java.util.Collection, TypeMirror)}.
 */
public class ContainsInferenceVariableTest {

    /** The type parameter {@code T} of the class. */
    private TypeVariable t;

    /** The type parameter {@code U extends T} of the method. */
    private TypeVariable u;

    /** The upper bound {@code U} of the type parameter {@code V}. */
    private TypeMirror vBound;

    /** The upper bound {@code @A U} of the type parameter {@code W}. */
    private TypeMirror wBound;

    /**
     * Compiles {@code class Gen<T> { <U extends T, V extends U, W extends @A U> void m() {} }} and
     * sets the fields.
     *
     * @throws IOException if the compilation fails
     */
    @Before
    public void compile() throws IOException {
        String code =
                "import java.lang.annotation.ElementType;\n"
                        + "import java.lang.annotation.Target;\n"
                        + "@Target(ElementType.TYPE_USE) @interface A {}\n"
                        + "class Gen<T> {\n"
                        + "    <U extends T, V extends U, W extends @A U> void m() {}\n"
                        + "}\n";
        JavaFileObject source =
                new SimpleJavaFileObject(
                        URI.create("string:///Gen.java"), JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return code;
                    }
                };
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        JavacTask task =
                (JavacTask)
                        compiler.getTask(
                                null,
                                null,
                                null,
                                Collections.singletonList("-proc:none"),
                                null,
                                Collections.singletonList(source));
        task.analyze();
        TypeElement gen = task.getElements().getTypeElement("Gen");
        t = (TypeVariable) gen.getTypeParameters().get(0).asType();
        ExecutableElement m =
                (ExecutableElement)
                        gen.getEnclosedElements().stream()
                                .filter(e -> e.getKind() == ElementKind.METHOD)
                                .findFirst()
                                .get();
        u = (TypeVariable) m.getTypeParameters().get(0).asType();
        vBound = ((TypeVariable) m.getTypeParameters().get(1).asType()).getUpperBound();
        wBound = ((TypeVariable) m.getTypeParameters().get(2).asType()).getUpperBound();
    }

    /** Without leaves, the search goes through the bound of {@code U} and finds {@code T}. */
    @Test
    public void searchesBoundsWithoutLeaves() {
        List<TypeVariable> search = Collections.singletonList(t);
        Assert.assertTrue(ContainsInferenceVariable.hasAnyTypeVariable(search, vBound));
        Assert.assertTrue(ContainsInferenceVariable.hasAnyTypeVariable(search, wBound));
    }

    /** The bound of a leaf is not searched, whether or not the use of the leaf is annotated. */
    @Test
    public void doesNotSearchBoundsOfLeaves() {
        List<TypeVariable> search = Collections.singletonList(t);
        List<TypeVariable> leaves = Collections.singletonList(u);
        Assert.assertFalse(ContainsInferenceVariable.hasAnyTypeVariable(search, leaves, vBound));
        Assert.assertFalse(ContainsInferenceVariable.hasAnyTypeVariable(search, leaves, wBound));
    }

    /** A type variable that is searched for and a leaf counts where it appears itself. */
    @Test
    public void findsSearchedLeaf() {
        List<TypeVariable> both = Collections.singletonList(u);
        Assert.assertTrue(ContainsInferenceVariable.hasAnyTypeVariable(both, both, u));
        Assert.assertTrue(ContainsInferenceVariable.hasAnyTypeVariable(both, both, wBound));
    }
}
