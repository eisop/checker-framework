package org.checkerframework.dataflow.cfg.builder;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.util.JavacTask;
import com.sun.tools.javac.api.BasicJavacTask;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;

import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGMethod;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.framework.testutil.InMemoryJavac;
import org.checkerframework.javacutil.BasicAnnotationProvider;
import org.checkerframework.javacutil.trees.TreeBuilder;
import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.ExecutableType;

/** Tests that a subclass can override {@link CFGTranslationPhaseOne#convertCallArguments}. */
public class ConvertCallArgumentsTest {

    /**
     * An override is called for method and constructor invocations.
     *
     * @throws IOException if javac cannot analyze the program
     */
    @Test
    public void overrideIsCalledForEachInvocation() throws IOException {
        JavacTask task =
                InMemoryJavac.task(
                        "C", "class C { void m(int i) { m(1); this.m(2); new Object(); } }");
        CompilationUnitTree root = task.parse().iterator().next();
        task.analyze();
        ProcessingEnvironment env =
                JavacProcessingEnvironment.instance(((BasicJavacTask) task).getContext());
        ClassTree classTree = (ClassTree) root.getTypeDecls().get(0);
        // Member 0 is the default constructor.
        MethodTree method = (MethodTree) classTree.getMembers().get(1);

        List<String> invocations = new ArrayList<>();
        new CFGTranslationPhaseOne(
                new TreeBuilder(env), new BasicAnnotationProvider(), false, false, env) {
            @Override
            protected List<Node> convertCallArguments(
                    ExpressionTree tree,
                    ExecutableElement executable,
                    ExecutableType executableType,
                    List<? extends ExpressionTree> actualExprs,
                    NewClassTree newClassTree) {
                invocations.add(tree.toString());
                return super.convertCallArguments(
                        tree, executable, executableType, actualExprs, newClassTree);
            }
        }.process(root, new CFGMethod(method, classTree));

        Assert.assertEquals(Arrays.asList("m(1)", "this.m(2)", "new Object()"), invocations);
    }
}
