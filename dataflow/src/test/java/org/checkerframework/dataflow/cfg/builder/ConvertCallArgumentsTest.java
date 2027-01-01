package org.checkerframework.dataflow.cfg.builder;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.tools.javac.api.JavacTaskImpl;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGMethod;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.javacutil.BasicAnnotationProvider;
import org.checkerframework.javacutil.trees.TreeBuilder;
import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.ExecutableType;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Tests that a subclass of {@link CFGTranslationPhaseOne} can override {@code convertCallArguments}
 * for method and constructor invocations.
 */
public class ConvertCallArgumentsTest {

    /** The program to translate. Its last member is the method {@code test}. */
    private static final String PROGRAM =
            "class C { void f(int i) {} void test() { f(1); this.f(2); new Object(); } }";

    /**
     * Tests that an override is called for each invocation.
     *
     * @throws IOException if the program cannot be parsed
     */
    @Test
    public void overrideIsCalledForEachInvocation() throws IOException {
        JavaFileObject file =
                new SimpleJavaFileObject(
                        URI.create("string:///C.java"), JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return PROGRAM;
                    }
                };
        JavacTaskImpl task =
                (JavacTaskImpl)
                        ToolProvider.getSystemJavaCompiler()
                                .getTask(
                                        null,
                                        null,
                                        null,
                                        Collections.singletonList("-proc:none"),
                                        null,
                                        Collections.singletonList(file));
        CompilationUnitTree root = task.parse().iterator().next();
        task.analyze();
        ProcessingEnvironment env = JavacProcessingEnvironment.instance(task.getContext());
        ClassTree classTree = (ClassTree) root.getTypeDecls().get(0);
        MethodTree test =
                (MethodTree) classTree.getMembers().get(classTree.getMembers().size() - 1);

        List<String> invocations = new ArrayList<>();
        new CFGTranslationPhaseOne(
                new TreeBuilder(env), new BasicAnnotationProvider(), false, false, env) {
            @Override
            protected List<Node> convertCallArguments(
                    ExpressionTree tree,
                    ExecutableElement executable,
                    ExecutableType executableType,
                    List<? extends ExpressionTree> actualExprs,
                    @Nullable NewClassTree newClassTree) {
                invocations.add(tree.toString());
                return super.convertCallArguments(
                        tree, executable, executableType, actualExprs, newClassTree);
            }
        }.process(root, new CFGMethod(test, classTree));

        Assert.assertEquals(Arrays.asList("f(1)", "this.f(2)", "new Object()"), invocations);
    }
}
