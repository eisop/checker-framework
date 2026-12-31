package org.checkerframework.dataflow.expression;

import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.interning.qual.EqualsMethod;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.dataflow.cfg.node.ArrayAccessNode;
import org.checkerframework.dataflow.cfg.node.ArrayCreationNode;
import org.checkerframework.dataflow.cfg.node.BinaryOperationNode;
import org.checkerframework.dataflow.cfg.node.ClassNameNode;
import org.checkerframework.dataflow.cfg.node.FieldAccessNode;
import org.checkerframework.dataflow.cfg.node.LocalVariableNode;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.NarrowingConversionNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.OperandValueNode;
import org.checkerframework.dataflow.cfg.node.StringConversionNode;
import org.checkerframework.dataflow.cfg.node.SuperNode;
import org.checkerframework.dataflow.cfg.node.ThisNode;
import org.checkerframework.dataflow.cfg.node.UnaryOperationNode;
import org.checkerframework.dataflow.cfg.node.ValueLiteralNode;
import org.checkerframework.dataflow.cfg.node.WideningConversionNode;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.CollectionsPlume;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Name;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

// The Lock Checker also supports "<self>" as a JavaExpression, but that is implemented in the Lock
// Checker.
// There are no special subclasses (AST nodes) for "<self>".
/**
 * This class represents a Java expression and its type. It does not represent all possible Java
 * expressions. For example, it does not represent a ternary conditional expression {@code ?:},
 * because there is no CFG node for that expression (the expression is turned into multiple CFG
 * nodes). Use {@link org.checkerframework.dataflow.expression.Unknown} for unrepresentable
 * expressions).
 *
 * <p>This class's representation is like an AST: subparts are also expressions. For declared names
 * (fields, local variables, and methods), it also contains an Element.
 *
 * <p>Each subclass represents a different type of expression, such as {@link
 * org.checkerframework.dataflow.expression.MethodCall}, {@link
 * org.checkerframework.dataflow.expression.ArrayAccess}, {@link
 * org.checkerframework.dataflow.expression.LocalVariable}, etc.
 *
 * @see <a href="https://eisop.github.io/cf/manual/#java-expressions-as-arguments">the syntax of
 *     Java expressions supported by the Checker Framework</a>
 */
public abstract class JavaExpression {
    /** The type of this expression. */
    protected final TypeMirror type;

    /**
     * Create a JavaExpression.
     *
     * @param type the type of the expression
     */
    protected JavaExpression(TypeMirror type) {
        assert type != null;
        this.type = type;
    }

    public TypeMirror getType() {
        return type;
    }

    /**
     * Returns true if some subexpression is of given class.
     *
     * <p>If you want to debug and determine <em>which</em> subexpression is of the given class, use
     * {@link #containedOfClass}.
     *
     * @param clazz the JavaExpression subclass to search for
     * @return true if some subexpression's class is the given class
     */
    @Pure
    public final boolean containsOfClass(Class<? extends JavaExpression> clazz) {
        return containedOfClass(clazz) != null;
    }

    /**
     * Returns the first subexpression whose class is the given class, or null.
     *
     * <p>This is intended as a diagnostic aid; most clients will use {@link #containsOfClass}.
     *
     * @param <T> the type corresponding to {@code clazz}
     * @param clazz the JavaExpression subclass to search for
     * @return true if some subexpression whose class is the given class
     */
    @Pure
    public abstract <T extends JavaExpression> @Nullable T containedOfClass(Class<T> clazz);

    /**
     * Returns true if some subexpression is {@link Unknown}.
     *
     * <p>If you want to debug and determine <em>which</em> subexpression is of the given class, use
     * {@link #containedUnknown}.
     *
     * @return true if some subexpression is {@link Unknown}
     */
    @Pure
    public final boolean containsUnknown() {
        return containsOfClass(Unknown.class);
    }

    /**
     * Returns the first subexpression whose class is {@link Unknown}, or null.
     *
     * <p>This is intended as a diagnostic aid; most clients will use {@link #containsUnknown}.
     *
     * @return the first subexpression whose class is {@link Unknown}, or null
     */
    @Pure
    public final @Nullable Unknown containedUnknown() {
        return containedOfClass(Unknown.class);
    }

    /**
     * Returns true if the expression is pure: evaluating it has no side effects, and evaluating it
     * again in the same heap yields the same value. A method call is pure only if the method is
     * both deterministic and side-effect-free.
     *
     * @param provider an annotation provider (a type factory)
     * @return true if this expression is pure
     */
    @Pure
    public abstract boolean isPure(AnnotationProvider provider);

    /**
     * Returns true if all the expressions in the list are pure.
     *
     * @param list the list whose elements to test
     * @param provider an annotation provider (a type factory)
     * @return true if all the expressions in the list are pure
     */
    @Pure
    public static boolean listIsPure(
            List<? extends @Nullable JavaExpression> list, AnnotationProvider provider) {
        for (int i = 0, n = list.size(); i < n; ++i) {
            JavaExpression je = list.get(i);
            if (je != null && !je.isPure(provider)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns true if some subexpression of this can be assigned to from outside the current method
     * body.
     *
     * <p>This is false for local variables, the self reference, final field accesses whose receiver
     * is not {@link #isAssignableByOtherCode}, and operations whose operands are all not {@link
     * #isModifiableByOtherCode}.
     *
     * @return true if some subexpression of this can be assigned to from outside the current method
     *     body
     * @see #isModifiableByOtherCode
     */
    @Pure
    public abstract boolean isAssignableByOtherCode();

    /**
     * Returns true if the value this expression stands for can be changed by a method call;
     * equivalently, if the value this expression evaluates to can be changed by a side effect from
     * outside the containing method.
     *
     * <p>Approximately, this returns true if the expression is {@link #isAssignableByOtherCode} or
     * its type is mutable. ({@code String} is an immutable type.)
     *
     * @return true if the value of this expression can be changed from outside the current method
     *     body
     * @see #isAssignableByOtherCode
     */
    @Pure
    public abstract boolean isModifiableByOtherCode();

    /**
     * Returns true if and only if the two Java expressions are syntactically identical.
     *
     * <p>This exists for use by {@link #containsSyntacticEqualJavaExpression}.
     *
     * @param je the other Java expression to compare to this one
     * @return true if and only if the two Java expressions are syntactically identical
     */
    @EqualsMethod
    @Pure
    public abstract boolean syntacticEquals(JavaExpression je);

    /**
     * Returns true if the corresponding list elements satisfy {@link #syntacticEquals}.
     *
     * @param lst1 the first list to compare
     * @param lst2 the second list to compare
     * @return true if the corresponding list elements satisfy {@link #syntacticEquals}
     */
    @Pure
    public static boolean syntacticEqualsList(
            List<? extends @Nullable JavaExpression> lst1,
            List<? extends @Nullable JavaExpression> lst2) {
        if (lst1.size() != lst2.size()) {
            return false;
        }
        for (int i = 0; i < lst1.size(); i++) {
            JavaExpression dim1 = lst1.get(i);
            JavaExpression dim2 = lst2.get(i);
            if (dim1 == null && dim2 == null) {
                // Continue to next index.
            } else if (dim1 == null || dim2 == null) {
                return false;
            } else {
                if (!dim1.syntacticEquals(dim2)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Returns true if and only if this contains a JavaExpression that is syntactically equal to
     * {@code other}.
     *
     * @param other the JavaExpression to search for
     * @return true if and only if this contains a JavaExpression that is syntactically equal to
     *     {@code other}
     */
    @Pure
    public abstract boolean containsSyntacticEqualJavaExpression(JavaExpression other);

    /**
     * Returns true if the given list contains a JavaExpression that is syntactically equal to
     * {@code other}.
     *
     * @param list the list in which to search for a match
     * @param other the JavaExpression to search for
     * @return true if and only if the list contains a JavaExpression that is syntactically equal to
     *     {@code other}
     */
    @Pure
    public static boolean listContainsSyntacticEqualJavaExpression(
            List<? extends @Nullable JavaExpression> list, JavaExpression other) {
        for (int i = 0, n = list.size(); i < n; i++) {
            JavaExpression je = list.get(i);
            if (je != null && je.containsSyntacticEqualJavaExpression(other)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if and only if {@code other} appears anywhere in this or an expression appears
     * in this such that {@code other} might alias this expression, and that expression is
     * modifiable.
     *
     * <p>This is always true, except for cases where the Java type information prevents aliasing
     * and none of the subexpressions can alias 'other'.
     */
    @Pure
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        return this.equals(other) || store.canAlias(this, other);
    }

    /**
     * Format this verbosely, for debugging.
     *
     * @return a verbose string representation of this
     */
    @Pure
    public String toStringDebug() {
        return String.format("%s(%s): %s", getClass().getSimpleName(), type, toString());
    }

    //
    // Static methods
    //

    /**
     * Returns the Java expression for a {@link FieldAccessNode}. The result may contain {@link
     * Unknown} as receiver.
     *
     * @param node the FieldAccessNode to convert to a JavaExpression
     * @return the {@link FieldAccess} or {@link ClassName} that corresponds to {@code node}
     */
    public static JavaExpression fromNodeFieldAccess(FieldAccessNode node) {
        Node receiverNode = node.getReceiver();
        String fieldName = node.getFieldName();
        if (fieldName.equals("this")) {
            // The CFG represents "className.this" as a FieldAccessNode, but it isn't a field
            // access.
            return new ThisReference(receiverNode.getType());
        } else if (fieldName.equals("class")) {
            // The CFG represents "className.class" as a FieldAccessNode; bit it is a class literal.
            return new ClassName(receiverNode.getType());
        }
        JavaExpression receiver;
        if (node.isStatic()) {
            receiver = new ClassName(receiverNode.getType());
        } else {
            receiver = fromNode(receiverNode);
        }
        return new FieldAccess(receiver, node);
    }

    /**
     * Returns the internal representation (as {@link FieldAccess}) of a {@link FieldAccessNode}.
     * The result may contain {@link Unknown} as receiver.
     *
     * @param node the ArrayAccessNode to convert to a JavaExpression
     * @return the internal representation (as {@link FieldAccess}) of a {@link FieldAccessNode}.
     *     Can contain {@link Unknown} as receiver.
     */
    public static ArrayAccess fromArrayAccess(ArrayAccessNode node) {
        JavaExpression array = fromNode(node.getArray());
        JavaExpression index = fromNode(node.getIndex());
        return new ArrayAccess(node.getType(), array, index);
    }

    /**
     * We ignore operations such as widening and narrowing when computing the internal
     * representation.
     *
     * @param receiverNode a node to convert to a JavaExpression
     * @return the internal representation of the given node. Might contain {@link Unknown}.
     */
    public static JavaExpression fromNode(Node receiverNode) {
        JavaExpression result = null;
        if (receiverNode instanceof FieldAccessNode) {
            result = fromNodeFieldAccess((FieldAccessNode) receiverNode);
        } else if (receiverNode instanceof ThisNode) {
            result = new ThisReference(receiverNode.getType());
        } else if (receiverNode instanceof SuperNode) {
            result = superReference(((SuperNode) receiverNode).getTree());
        } else if (receiverNode instanceof LocalVariableNode) {
            LocalVariableNode lv = (LocalVariableNode) receiverNode;
            result = new LocalVariable(lv);
        } else if (receiverNode instanceof ArrayAccessNode) {
            ArrayAccessNode a = (ArrayAccessNode) receiverNode;
            result = fromArrayAccess(a);
        } else if (receiverNode instanceof StringConversionNode) {
            // ignore string conversion
            return fromNodeWithoutUnboxing(((StringConversionNode) receiverNode).getOperand());
        } else if (receiverNode instanceof WideningConversionNode) {
            // ignore widening
            return fromNodeWithoutUnboxing(((WideningConversionNode) receiverNode).getOperand());
        } else if (receiverNode instanceof NarrowingConversionNode) {
            // ignore narrowing
            return fromNodeWithoutUnboxing(((NarrowingConversionNode) receiverNode).getOperand());
        } else if (receiverNode instanceof OperandValueNode) {
            // No expression denotes the value.
            return new Unknown(receiverNode.getType());
        } else if (receiverNode instanceof UnaryOperationNode) {
            UnaryOperationNode uopn = (UnaryOperationNode) receiverNode;
            return new UnaryOperation(uopn, fromNodeWithoutUnboxing(uopn.getOperand()));
        } else if (receiverNode instanceof BinaryOperationNode) {
            BinaryOperationNode bopn = (BinaryOperationNode) receiverNode;
            return new BinaryOperation(
                    bopn,
                    fromNodeWithoutUnboxing(bopn.getLeftOperand()),
                    fromNodeWithoutUnboxing(bopn.getRightOperand()));
        } else if (receiverNode instanceof ClassNameNode) {
            ClassNameNode cn = (ClassNameNode) receiverNode;
            result = new ClassName(cn.getType());
        } else if (receiverNode instanceof ValueLiteralNode) {
            ValueLiteralNode vn = (ValueLiteralNode) receiverNode;
            result = new ValueLiteral(vn.getType(), vn);
        } else if (receiverNode instanceof ArrayCreationNode) {
            ArrayCreationNode an = (ArrayCreationNode) receiverNode;
            List<@Nullable JavaExpression> dimensions =
                    CollectionsPlume.mapList(JavaExpression::fromNode, an.getDimensions());
            List<JavaExpression> initializers =
                    CollectionsPlume.mapList(
                            JavaExpression::fromNodeWithoutUnboxing, an.getInitializers());
            result = new ArrayCreation(an.getType(), dimensions, initializers);
        } else if (receiverNode instanceof MethodInvocationNode) {
            MethodInvocationNode mn = (MethodInvocationNode) receiverNode;
            MethodInvocationTree t = mn.getTree();
            if (t == null) {
                throw new BugInCF("Unexpected null tree for node: " + mn);
            }
            assert TreeUtils.isUseOfElement(t) : "@AssumeAssertion(nullness): tree kind";
            ExecutableElement invokedMethod = TreeUtils.elementFromUse(t);

            // Note that the method might not be pure.
            List<JavaExpression> parameters = argumentNodesToJavaExpressions(mn.getArguments());
            JavaExpression methodReceiver;
            if (ElementUtils.isStatic(invokedMethod)) {
                methodReceiver = new ClassName(mn.getTarget().getReceiver().getType());
            } else {
                methodReceiver = fromNode(mn.getTarget().getReceiver());
            }
            result = new MethodCall(mn.getType(), invokedMethod, methodReceiver, parameters);
        }

        if (result == null) {
            result = new Unknown(receiverNode);
        }
        return result;
    }

    /**
     * Converts a javac {@link ExpressionTree} to a CF JavaExpression. The result might contain
     * {@link Unknown}.
     *
     * <p>We ignore operations such as widening and narrowing when computing the JavaExpression. A
     * parenthesized expression has the JavaExpression of the expression inside the parentheses, as
     * the CFG has no node for parentheses.
     *
     * <p>The receiver of an unqualified access to an instance member is the {@code this} of the
     * class that declares the member. That is the {@code this} that the CFG uses only if the access
     * is in that class; use {@link #fromTree(ExpressionTree, TypeMirror)} for a JavaExpression that
     * is compared with those in a store.
     *
     * @param tree a javac tree
     * @return a JavaExpression for the given javac tree
     */
    public static JavaExpression fromTree(ExpressionTree tree) {
        return fromTree(tree, null);
    }

    /**
     * Converts a javac {@link ExpressionTree} to a CF JavaExpression, as {@link
     * #fromTree(ExpressionTree)} does, except for the receiver of an unqualified access to an
     * instance member. That receiver is the {@code this} of the innermost class, among {@code
     * enclosingType} and the classes that enclose it, that has the member: the class that declares
     * it, or a subclass of it that inherits it. The CFG uses the same {@code this} for an {@link
     * org.checkerframework.dataflow.cfg.node.ImplicitThisNode}.
     *
     * @param tree a javac tree
     * @param enclosingType the type of the innermost class that encloses {@code tree}; if null, the
     *     result is that of {@link #fromTree(ExpressionTree)}
     * @return a JavaExpression for the given javac tree
     */
    public static JavaExpression fromTree(ExpressionTree tree, @Nullable TypeMirror enclosingType) {
        JavaExpression result;
        switch (tree.getKind()) {
            case PARENTHESIZED:
                // The CFG has no node for parentheses.
                return fromTree(TreeUtils.withoutParens(tree), enclosingType);

            case ARRAY_ACCESS:
                ArrayAccessTree a = (ArrayAccessTree) tree;
                JavaExpression arrayAccessExpression = fromTree(a.getExpression(), enclosingType);
                JavaExpression index = fromTree(a.getIndex(), enclosingType);
                result = new ArrayAccess(TreeUtils.typeOf(a), arrayAccessExpression, index);
                break;

            case BOOLEAN_LITERAL:
            case CHAR_LITERAL:
            case DOUBLE_LITERAL:
            case FLOAT_LITERAL:
            case INT_LITERAL:
            case LONG_LITERAL:
            case NULL_LITERAL:
            case STRING_LITERAL:
                LiteralTree vn = (LiteralTree) tree;
                result = new ValueLiteral(TreeUtils.typeOf(tree), vn.getValue());
                break;

            case NEW_ARRAY:
                NewArrayTree newArrayTree = (NewArrayTree) tree;
                List<@Nullable JavaExpression> dimensions;
                if (newArrayTree.getDimensions() == null) {
                    dimensions = Collections.emptyList();
                } else {
                    dimensions = new ArrayList<>(newArrayTree.getDimensions().size());
                    for (ExpressionTree dimension : newArrayTree.getDimensions()) {
                        dimensions.add(fromTree(dimension, enclosingType));
                    }
                }
                List<JavaExpression> initializers;
                if (newArrayTree.getInitializers() == null) {
                    initializers = Collections.emptyList();
                } else {
                    initializers = new ArrayList<>(newArrayTree.getInitializers().size());
                    for (ExpressionTree initializer : newArrayTree.getInitializers()) {
                        initializers.add(fromTree(initializer, enclosingType));
                    }
                }

                result = new ArrayCreation(TreeUtils.typeOf(tree), dimensions, initializers);
                break;

            case METHOD_INVOCATION:
                MethodInvocationTree mn = (MethodInvocationTree) tree;
                assert TreeUtils.isUseOfElement(mn) : "@AssumeAssertion(nullness): tree kind";
                ExecutableElement invokedMethod = TreeUtils.elementFromUse(mn);

                // Note that the method might not be pure.
                List<JavaExpression> parameters =
                        argumentTreesToJavaExpressions(
                                mn, invokedMethod, mn.getArguments(), enclosingType);
                JavaExpression methodReceiver;
                if (ElementUtils.isStatic(invokedMethod)) {
                    @SuppressWarnings(
                            "nullness:assignment" // enclosingTypeElement(ExecutableElement):
                    // @NonNull
                    )
                    @NonNull TypeElement methodType =
                            ElementUtils.enclosingTypeElement(invokedMethod);
                    methodReceiver = new ClassName(methodType.asType());
                } else {
                    methodReceiver = getReceiver(mn, enclosingType);
                }
                TypeMirror resultType = TreeUtils.typeOf(mn);
                result = new MethodCall(resultType, invokedMethod, methodReceiver, parameters);
                break;

            case MEMBER_SELECT:
                result = fromMemberSelect((MemberSelectTree) tree, enclosingType);
                break;

            case IDENTIFIER:
                IdentifierTree identifierTree = (IdentifierTree) tree;
                TypeMirror typeOfId = TreeUtils.typeOf(identifierTree);
                Name identifierName = identifierTree.getName();
                if (InternalUtils.isThisName(identifierName)) {
                    result = new ThisReference(typeOfId);
                    break;
                } else if (InternalUtils.isSuperName(identifierName)) {
                    result = superReference(identifierTree);
                    break;
                }
                assert TreeUtils.isUseOfElement(identifierTree)
                        : "@AssumeAssertion(nullness): tree kind";
                Element ele = TreeUtils.elementFromUse(identifierTree);
                if (ele == null) {
                    result = null;
                } else if (ElementUtils.isTypeElement(ele)) {
                    result = new ClassName(ele.asType());
                } else {
                    result =
                            fromVariableElement(
                                    typeOfId, (VariableElement) ele, identifierTree, enclosingType);
                }
                break;

            case UNARY_PLUS:
                return fromTree(((UnaryTree) tree).getExpression(), enclosingType);
            case BITWISE_COMPLEMENT:
            case LOGICAL_COMPLEMENT:
            case POSTFIX_DECREMENT:
            case POSTFIX_INCREMENT:
            case PREFIX_DECREMENT:
            case PREFIX_INCREMENT:
            case UNARY_MINUS:
                JavaExpression operand =
                        fromTree(((UnaryTree) tree).getExpression(), enclosingType);
                return new UnaryOperation(TreeUtils.typeOf(tree), tree.getKind(), operand);

            case CONDITIONAL_AND:
            case CONDITIONAL_OR:
            case DIVIDE:
            case EQUAL_TO:
            case GREATER_THAN:
            case GREATER_THAN_EQUAL:
            case LEFT_SHIFT:
            case LESS_THAN:
            case LESS_THAN_EQUAL:
            case MINUS:
            case MULTIPLY:
            case NOT_EQUAL_TO:
            case OR:
            case PLUS:
            case REMAINDER:
            case RIGHT_SHIFT:
            case UNSIGNED_RIGHT_SHIFT:
            case XOR:
                BinaryTree binaryTree = (BinaryTree) tree;
                JavaExpression left = fromTree(binaryTree.getLeftOperand(), enclosingType);
                JavaExpression right = fromTree(binaryTree.getRightOperand(), enclosingType);
                return new BinaryOperation(TreeUtils.typeOf(tree), tree.getKind(), left, right);

            default:
                result = null;
        }

        if (result == null) {
            result = new Unknown(tree);
        }
        return result;
    }

    /**
     * Returns the Java expression corresponding to the given variable tree {@code tree}.
     *
     * @param tree a variable tree
     * @return a JavaExpression for {@code tree}
     */
    public static JavaExpression fromVariableTree(VariableTree tree) {
        // The class that declares the variable is the innermost class that encloses the tree.
        return fromVariableElement(
                TreeUtils.typeOf(tree), TreeUtils.elementFromDeclaration(tree), tree, null);
    }

    /**
     * Returns the Java expression corresponding to the given variable element {@code ele}.
     *
     * @param typeOfEle the type of {@code ele}
     * @param ele element whose JavaExpression is returned
     * @param tree the tree for the variable
     * @param enclosingType the type of the innermost class that encloses {@code tree}, or null; see
     *     {@link #getImplicitReceiver(Element, TypeMirror)}
     * @return the Java expression corresponding to the given variable element {@code ele}
     */
    private static JavaExpression fromVariableElement(
            TypeMirror typeOfEle,
            @Nullable VariableElement ele,
            Tree tree,
            @Nullable TypeMirror enclosingType) {
        if (ele == null) {
            return new Unknown(tree);
        }
        switch (ele.getKind()) {
            case LOCAL_VARIABLE:
            case RESOURCE_VARIABLE:
            case EXCEPTION_PARAMETER:
            case PARAMETER:
                return new LocalVariable(ele);
            case FIELD:
            case ENUM_CONSTANT:
                // Implicit access expression, such as "this" or a class name
                return new FieldAccess(getImplicitReceiver(ele, enclosingType), typeOfEle, ele);
            default:
                if (ElementUtils.isBindingVariable(ele)) {
                    return new LocalVariable(ele);
                }
                throw new BugInCF(
                        "Unexpected kind of VariableTree: kind: %s element: %s",
                        ele.getKind(), ele);
        }
    }

    /**
     * Creates a JavaExpression from the {@code memberSelectTree}.
     *
     * @param memberSelectTree tree
     * @param enclosingType the type of the innermost class that encloses {@code memberSelectTree},
     *     or null; see {@link #getImplicitReceiver(Element, TypeMirror)}
     * @return a JavaExpression for {@code memberSelectTree}
     */
    private static JavaExpression fromMemberSelect(
            MemberSelectTree memberSelectTree, @Nullable TypeMirror enclosingType) {
        TypeMirror expressionType = TreeUtils.typeOf(memberSelectTree.getExpression());
        if (TreeUtils.isClassLiteral(memberSelectTree)) {
            // the identifier is "class"
            return new ClassName(expressionType);
        }
        if (TreeUtils.isExplicitThisDereference(memberSelectTree)) {
            // the identifier is "class"
            return new ThisReference(expressionType);
        }

        assert TreeUtils.isUseOfElement(memberSelectTree) : "@AssumeAssertion(nullness): tree kind";
        Element ele = TreeUtils.elementFromUse(memberSelectTree);
        if (ElementUtils.isTypeElement(ele)) {
            // o instanceof MyClass.InnerClass
            // o instanceof MyClass.InnerInterface
            TypeMirror selectType = TreeUtils.typeOf(memberSelectTree);
            return new ClassName(selectType);
        }
        switch (ele.getKind()) {
            case METHOD:
            case CONSTRUCTOR:
                return fromTree(memberSelectTree.getExpression(), enclosingType);
            case ENUM_CONSTANT:
            case FIELD:
                TypeMirror fieldType = TreeUtils.typeOf(memberSelectTree);
                JavaExpression je = fromTree(memberSelectTree.getExpression(), enclosingType);
                return new FieldAccess(je, fieldType, (VariableElement) ele);
            default:
                throw new BugInCF("Unexpected element kind: %s element: %s", ele.getKind(), ele);
        }
    }

    /**
     * Returns the parameters of {@code methodEle} as {@link LocalVariable}s.
     *
     * @param methodEle the method element
     * @return list of parameters as {@link LocalVariable}s
     */
    public static List<JavaExpression> getParametersAsLocalVariables(ExecutableElement methodEle) {
        return CollectionsPlume.mapList(LocalVariable::new, methodEle.getParameters());
    }

    /**
     * Returns the parameters of {@code methodEle} as {@link FormalParameter}s.
     *
     * @param methodEle the method element
     * @return list of parameters as {@link FormalParameter}s
     */
    public static List<FormalParameter> getFormalParameters(ExecutableElement methodEle) {
        List<FormalParameter> parameters = new ArrayList<>(methodEle.getParameters().size());
        int oneBasedIndex = 1;
        for (VariableElement variableElement : methodEle.getParameters()) {
            parameters.add(new FormalParameter(oneBasedIndex, variableElement));
            oneBasedIndex++;
        }
        return parameters;
    }

    //
    // Obtaining the receiver
    //

    /**
     * Returns the receiver of the given invocation.
     *
     * @param accessTree a method or constructor invocation
     * @return the receiver of the given invocation
     */
    public static JavaExpression getReceiver(ExpressionTree accessTree) {
        return getReceiver(accessTree, null);
    }

    /**
     * Returns the receiver of the given invocation. An implicit receiver of a method invocation is
     * the one that the CFG uses; see {@link #getImplicitReceiver(Element, TypeMirror)}.
     *
     * @param accessTree a method or constructor invocation
     * @param enclosingType the type of the innermost class that encloses {@code accessTree}; if
     *     null, the result is that of {@link #getReceiver(ExpressionTree)}
     * @return the receiver of the given invocation
     */
    private static JavaExpression getReceiver(
            ExpressionTree accessTree, @Nullable TypeMirror enclosingType) {
        // TODO: Handle field accesses too?
        assert accessTree instanceof MethodInvocationTree || accessTree instanceof NewClassTree;
        ExpressionTree receiverTree = TreeUtils.getReceiverTree(accessTree);
        if (receiverTree != null) {
            return fromTree(receiverTree, enclosingType);
        } else {
            Element ele = TreeUtils.elementFromUse(accessTree);
            if (ele == null) {
                throw new BugInCF("TreeUtils.elementFromUse(" + accessTree + ") => null");
            }
            return getImplicitReceiver(ele, enclosingType);
        }
    }

    /**
     * Returns the {@code super} of the given identifier.
     *
     * @param superTree an identifier {@code super} that is not the method of a constructor
     *     invocation
     * @return the {@code super} of {@code superTree}
     */
    private static SuperReference superReference(IdentifierTree superTree) {
        // javac gives `super` a field symbol whose owner is the class in which it is used.
        Element superField = TreeUtils.elementFromUse(superTree);
        return new SuperReference(
                TreeUtils.typeOf(superTree), (TypeElement) superField.getEnclosingElement());
    }

    /**
     * Returns the implicit receiver of ele.
     *
     * <p>Returns either a new ClassName or a new ThisReference depending on whether ele is static
     * or not. The passed element must be a field, method, or class.
     *
     * <p>When this returns a ThisReference, its type is the class that declares {@code ele}, which
     * is not necessarily the type of {@code this} at the invocation site.
     *
     * @param ele a field, method, or class
     * @return either a new ClassName or a new ThisReference depending on whether ele is static or
     *     not
     */
    public static JavaExpression getImplicitReceiver(Element ele) {
        TypeElement enclosingTypeElement = ElementUtils.enclosingTypeElement(ele);
        if (enclosingTypeElement == null) {
            throw new BugInCF("getImplicitReceiver's arg has no enclosing type: " + ele);
        }
        TypeMirror enclosingType = enclosingTypeElement.asType();
        if (ElementUtils.isStatic(ele)) {
            return new ClassName(enclosingType);
        } else {
            return new ThisReference(enclosingType);
        }
    }

    /**
     * Returns the implicit receiver of an unqualified use of {@code ele} in the class {@code
     * enclosingType}.
     *
     * <p>For an instance field or method, that is the {@code this} of the innermost class, among
     * {@code enclosingType} and the classes that enclose it, of which {@code ele} is a member: the
     * class that declares {@code ele}, or a subclass of it that inherits {@code ele}. The CFG uses
     * the same {@code this} for an {@link org.checkerframework.dataflow.cfg.node.ImplicitThisNode}.
     * In a subclass or in an inner class of the class that declares {@code ele}, it differs from
     * the {@code this} that {@link #getImplicitReceiver(Element)} returns.
     *
     * @param ele a field, method, or class
     * @param enclosingType the type of the innermost class that encloses the use of {@code ele}; if
     *     null, the result is that of {@link #getImplicitReceiver(Element)}
     * @return the implicit receiver of an unqualified use of {@code ele} in {@code enclosingType}
     */
    /*package-private*/ static JavaExpression getImplicitReceiver(
            Element ele, @Nullable TypeMirror enclosingType) {
        ElementKind kind = ele.getKind();
        if (enclosingType == null
                || ElementUtils.isStatic(ele)
                || !(kind.isField() || kind == ElementKind.METHOD)) {
            return getImplicitReceiver(ele);
        }
        TypeElement declaringClass = ElementUtils.enclosingTypeElement(ele);
        if (declaringClass == null) {
            throw new BugInCF("getImplicitReceiver's arg has no enclosing type: " + ele);
        }
        TypeElement thisClass = TypesUtils.getTypeElement(enclosingType);
        while (thisClass != null && !ElementUtils.isMemberOf(ele, thisClass)) {
            thisClass = ElementUtils.strictEnclosingTypeElement(thisClass);
        }
        // As in the CFG, the type of the `this` is the type of the class declaration.
        return new ThisReference((thisClass == null ? declaringClass : thisClass).asType());
    }

    /**
     * Returns the class whose {@code this} is the enclosing instance of an object, for an object
     * that is created or used without naming its enclosing instance (JLS 8.8.7.1 and 15.9.2).
     *
     * <p>A local or anonymous class captures the {@code this} of the class that lexically encloses
     * it, so the result is {@code outerClass}. The same holds for a member of such a class. For any
     * other member class, the result is the innermost class that is {@code outerClass} or a
     * subclass of it, because the subclass inherits the member class.
     *
     * @param innerClass the inner class of the object, or null if it is not known
     * @param outerClass a class that encloses {@code innerClass}
     * @param scope the innermost class that encloses the use, or null if it is not known
     * @return {@code outerClass}, or a subclass of it that is {@code scope} or encloses it
     * @see ElementUtils#findClassWithMember(TypeElement, TypeElement)
     */
    /*package-private*/ static TypeElement classOfEnclosingInstance(
            @Nullable TypeElement innerClass, TypeElement outerClass, @Nullable TypeElement scope) {
        for (TypeElement c = innerClass;
                c != null;
                c = ElementUtils.strictEnclosingTypeElement(c)) {
            NestingKind nestingKind = c.getNestingKind();
            if (nestingKind == NestingKind.LOCAL || nestingKind == NestingKind.ANONYMOUS) {
                return outerClass;
            }
        }
        for (TypeElement c = scope; c != null; c = ElementUtils.strictEnclosingTypeElement(c)) {
            if (isSubclassOrSame(c, outerClass)) {
                return c;
            }
        }
        return outerClass;
    }

    /**
     * Returns true if {@code sub} is {@code sup}, or a subclass or a subinterface of it, or an
     * implementation of it.
     *
     * @param sub a class or interface
     * @param sup a class or interface
     * @return true if {@code sub} is {@code sup} or one of its subtypes
     */
    /*package-private*/ static boolean isSubclassOrSame(TypeElement sub, TypeElement sup) {
        if (sub.equals(sup) || ElementUtils.isObject(sup)) {
            return true;
        }
        TypeMirror superclass = sub.getSuperclass();
        if (superclass.getKind() == TypeKind.DECLARED
                && isSubclassOrSame((TypeElement) ((DeclaredType) superclass).asElement(), sup)) {
            return true;
        }
        for (TypeMirror superinterface : sub.getInterfaces()) {
            if (superinterface.getKind() == TypeKind.DECLARED
                    && isSubclassOrSame(
                            (TypeElement) ((DeclaredType) superinterface).asElement(), sup)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns either a new ClassName or ThisReference JavaExpression object for the enclosingType.
     *
     * <p>The Tree should be an expression or a statement that does not have a receiver or an
     * implicit receiver. For example, a local variable declaration.
     *
     * @param path a tree path
     * @param enclosingType type of the enclosing type
     * @return a new {@link ClassName} or {@link ThisReference} that is a JavaExpression object for
     *     the enclosingType
     */
    public static JavaExpression getPseudoReceiver(TreePath path, TypeMirror enclosingType) {
        if (TreePathUtil.isTreeInStaticScope(path)) {
            return new ClassName(enclosingType);
        } else {
            return new ThisReference(enclosingType);
        }
    }

    /**
     * Accept method of the visitor pattern.
     *
     * @param visitor the visitor to be applied to this JavaExpression
     * @param p the parameter for this operation
     * @param <R> result type of the operation
     * @param <P> parameter type
     * @return the result of visiting this
     */
    public abstract <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p);

    /**
     * Viewpoint-adapts {@code this}, an expression in the declaration of {@code field}, to an
     * access of {@code field} with receiver {@code receiver}.
     *
     * @param receiver receiver of the field access
     * @param field the accessed field
     * @return viewpoint-adapted version of this
     */
    public JavaExpression atFieldAccess(JavaExpression receiver, VariableElement field) {
        return ViewpointAdaptJavaExpression.viewpointAdapt(
                this, receiver, null, ElementUtils.enclosingTypeElement(field));
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code methodTree} by converting any {@code
     * FormalParameter} into {@code LocalVariable}s.
     *
     * @param methodTree method declaration tree
     * @return viewpoint-adapted version of this
     */
    public final JavaExpression atMethodBody(MethodTree methodTree) {
        List<JavaExpression> parametersJe =
                CollectionsPlume.mapList(
                        (VariableTree param) ->
                                new LocalVariable(TreeUtils.elementFromDeclaration(param)),
                        methodTree.getParameters());
        return ViewpointAdaptJavaExpression.viewpointAdapt(this, parametersJe);
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code methodInvocationTree}.
     *
     * <p>The receiver and the arguments are converted as {@link #fromTree(ExpressionTree)} does;
     * use {@link #atMethodInvocation(MethodInvocationTree, TypeMirror)} for a JavaExpression that
     * is compared with those in a store.
     *
     * @param methodInvocationTree method invocation
     * @return viewpoint-adapted version of this
     */
    public final JavaExpression atMethodInvocation(MethodInvocationTree methodInvocationTree) {
        return atMethodInvocation(methodInvocationTree, null);
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code methodInvocationTree}. The receiver and the
     * arguments are converted as {@link #fromTree(ExpressionTree, TypeMirror)} does, so that the
     * result is the same as that of {@link #atMethodInvocation(MethodInvocationNode)}.
     *
     * @param methodInvocationTree method invocation
     * @param enclosingType the type of the innermost class that encloses {@code
     *     methodInvocationTree}; if null, the result is that of {@link
     *     #atMethodInvocation(MethodInvocationTree)}
     * @return viewpoint-adapted version of this
     */
    public final JavaExpression atMethodInvocation(
            MethodInvocationTree methodInvocationTree, @Nullable TypeMirror enclosingType) {
        return atMethodInvocation(methodInvocationTree, enclosingType, null, 0);
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code methodInvocationTree}, as {@link
     * #atMethodInvocation(MethodInvocationTree, TypeMirror)} does, for a use of the result at a
     * given time during the evaluation of the invocation. The value of the receiver or of an
     * argument is an {@link Unknown} if its expression can have another value at that time.
     *
     * @param methodInvocationTree method invocation
     * @param enclosingType the type of the innermost class that encloses {@code
     *     methodInvocationTree}, or null
     * @param argumentChanges the changes that evaluating the arguments causes, or null to ignore
     *     them
     * @param evaluated the number of arguments that have been evaluated when the result is used
     * @return viewpoint-adapted version of this
     */
    public final JavaExpression atMethodInvocation(
            MethodInvocationTree methodInvocationTree,
            @Nullable TypeMirror enclosingType,
            @Nullable OperandChanges argumentChanges,
            int evaluated) {
        JavaExpression receiverJe = getReceiver(methodInvocationTree, enclosingType);
        ExecutableElement method = TreeUtils.elementFromUse(methodInvocationTree);
        List<JavaExpression> argumentsJe =
                argumentTreesToJavaExpressions(
                        methodInvocationTree,
                        method,
                        methodInvocationTree.getArguments(),
                        enclosingType);
        if (argumentChanges != null) {
            receiverJe = valueAt(receiverJe, 0, argumentChanges, evaluated);
            argumentsJe = valuesAt(argumentsJe, argumentChanges, evaluated);
        }
        return ViewpointAdaptJavaExpression.viewpointAdapt(
                this, receiverJe, argumentsJe, ElementUtils.enclosingTypeElement(method));
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code invocationNode}.
     *
     * @param invocationNode method invocation
     * @return viewpoint-adapted version of this
     */
    public final JavaExpression atMethodInvocation(MethodInvocationNode invocationNode) {
        return atMethodInvocation(
                invocationNode,
                invocationNode.getTarget().getReceiver(),
                invocationNode.getArguments());
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code invocationNode}, as {@link
     * #atMethodInvocation(MethodInvocationNode)} does, but uses the expression of an actual
     * receiver or argument even if a later argument can change its value (see {@link
     * OperandValueNode}). Do not use the result to store a fact about the value.
     *
     * @param invocationNode method invocation
     * @return viewpoint-adapted version of this
     */
    public final JavaExpression atMethodInvocationIgnoringChanges(
            MethodInvocationNode invocationNode) {
        return atMethodInvocation(
                invocationNode,
                withoutOperandValue(invocationNode.getTarget().getReceiver()),
                CollectionsPlume.mapList(
                        JavaExpression::withoutOperandValue, invocationNode.getArguments()));
    }

    /**
     * Returns the operand if the given node is an {@link OperandValueNode}, and otherwise the node.
     *
     * @param node a node
     * @return the operand of {@code node}, or {@code node}
     */
    private static Node withoutOperandValue(Node node) {
        return node instanceof OperandValueNode ? ((OperandValueNode) node).getOperand() : node;
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code invocationNode}.
     *
     * @param invocationNode method invocation
     * @param receiver the node to use for the receiver
     * @param arguments the nodes to use for the arguments
     * @return viewpoint-adapted version of this
     */
    private JavaExpression atMethodInvocation(
            MethodInvocationNode invocationNode, Node receiver, List<Node> arguments) {
        JavaExpression receiverJe = fromNode(receiver);
        List<JavaExpression> argumentsJe = argumentNodesToJavaExpressions(arguments);
        return ViewpointAdaptJavaExpression.viewpointAdapt(
                this,
                receiverJe,
                argumentsJe,
                ElementUtils.enclosingTypeElement(invocationNode.getTarget().getMethod()));
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code newClassTree}.
     *
     * <p>The enclosing expression and the arguments are converted as {@link
     * #fromTree(ExpressionTree)} does; use {@link #atConstructorInvocation(NewClassTree,
     * TypeMirror)} for a JavaExpression that is compared with those in a store.
     *
     * @param newClassTree constructor invocation
     * @return viewpoint-adapted version of this
     */
    public JavaExpression atConstructorInvocation(NewClassTree newClassTree) {
        return atConstructorInvocation(newClassTree, null);
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code newClassTree}. The enclosing expression and the
     * arguments are converted as {@link #fromTree(ExpressionTree, TypeMirror)} does.
     *
     * @param newClassTree constructor invocation
     * @param enclosingType the type of the innermost class that encloses {@code newClassTree}; if
     *     null, the result is that of {@link #atConstructorInvocation(NewClassTree)}
     * @return viewpoint-adapted version of this
     */
    public final JavaExpression atConstructorInvocation(
            NewClassTree newClassTree, @Nullable TypeMirror enclosingType) {
        return atConstructorInvocation(newClassTree, enclosingType, null, 0);
    }

    /**
     * Viewpoint-adapts {@code this} to the {@code newClassTree}, as {@link
     * #atConstructorInvocation(NewClassTree, TypeMirror)} does, for a use of the result at a given
     * time during the evaluation of the invocation. The value of the enclosing instance or of an
     * argument is an {@link Unknown} if its expression can have another value at that time.
     *
     * @param newClassTree constructor invocation
     * @param enclosingType the type of the innermost class that encloses {@code newClassTree}, or
     *     null
     * @param argumentChanges the changes that evaluating the arguments causes, or null to ignore
     *     them
     * @param evaluated the number of arguments that have been evaluated when the result is used
     * @return viewpoint-adapted version of this
     */
    public final JavaExpression atConstructorInvocation(
            NewClassTree newClassTree,
            @Nullable TypeMirror enclosingType,
            @Nullable OperandChanges argumentChanges,
            int evaluated) {
        ExecutableElement constructor = TreeUtils.elementFromUse(newClassTree);
        List<JavaExpression> argumentsJe =
                argumentTreesToJavaExpressions(
                        newClassTree, constructor, newClassTree.getArguments(), enclosingType);
        if (TreeUtils.hasSyntheticArgument(newClassTree)) {
            // Before Java 11, the first argument is the enclosing expression.
            argumentsJe = argumentsJe.subList(1, argumentsJe.size());
        }
        // For an anonymous class, the declaration that is adapted is that of the superclass
        // constructor.
        TypeElement constructedClass =
                ElementUtils.enclosingTypeElement(TreeUtils.getSuperConstructor(newClassTree));
        JavaExpression enclosingInstance =
                enclosingInstance(newClassTree, constructedClass, enclosingType);
        if (argumentChanges != null) {
            if (enclosingInstance != null) {
                enclosingInstance = valueAt(enclosingInstance, 0, argumentChanges, evaluated);
            }
            argumentsJe = valuesAt(argumentsJe, argumentChanges, evaluated);
        }
        return ViewpointAdaptJavaExpression.viewpointAdaptAtConstructorInvocation(
                this, enclosingInstance, argumentsJe, constructedClass);
    }

    /**
     * Applies {@link #valueAt} to the arguments of an invocation.
     *
     * @param arguments the expressions of the arguments
     * @param argumentChanges the changes that evaluating the arguments causes
     * @param evaluated the number of arguments that have been evaluated when the result is used
     * @return the expressions for the values that are passed
     */
    private static List<JavaExpression> valuesAt(
            List<JavaExpression> arguments, OperandChanges argumentChanges, int evaluated) {
        if (!argumentChanges.haveSideEffects(0, argumentChanges.size())) {
            return arguments;
        }
        List<JavaExpression> result = new ArrayList<>(arguments.size());
        for (int i = 0; i < arguments.size(); i++) {
            result.add(valueAt(arguments.get(i), i + 1, argumentChanges, evaluated));
        }
        return result;
    }

    /**
     * Returns an expression for the value of the receiver or an argument of an invocation, for a
     * use at a given time during the evaluation of the invocation.
     *
     * @param actual the expression of the receiver or an argument
     * @param position 0 for the receiver, and otherwise the 1-based index of the argument
     * @param argumentChanges the changes that evaluating the arguments causes
     * @param evaluated the number of arguments that have been evaluated when the result is used
     * @return {@code actual}, or an {@link Unknown} if the expression can have another value than
     *     the one that is passed
     */
    private static JavaExpression valueAt(
            JavaExpression actual, int position, OperandChanges argumentChanges, int evaluated) {
        // The arguments that are evaluated between `actual` and the use, in either order.
        int start = Math.min(position, evaluated);
        int end = position <= evaluated ? evaluated : position - 1;
        return argumentChanges.canChange(actual, start, end)
                ? new Unknown(actual.getType())
                : actual;
    }

    /**
     * Returns the enclosing instance of the object that {@code newClassTree} creates (JLS 15.9.2).
     *
     * @param newClassTree constructor invocation
     * @param constructedClass the class that is constructed, or null if it is not known
     * @param enclosingType the type of the innermost class that encloses {@code newClassTree}, or
     *     null if it is not known
     * @return {@code o} for {@code o.new Inner()}; for {@code new Inner()}, the {@code this} of the
     *     class that {@link #classOfEnclosingInstance} returns, which differs for member classes
     *     and local classes; null if {@code constructedClass} is not known or has no enclosing
     *     instance, as a static class or a local class in a static method
     */
    private static @Nullable JavaExpression enclosingInstance(
            NewClassTree newClassTree,
            @Nullable TypeElement constructedClass,
            @Nullable TypeMirror enclosingType) {
        ExpressionTree enclosingExpression = TreeUtils.getEnclosingExpression(newClassTree);
        if (enclosingExpression != null) {
            return fromTree(enclosingExpression, enclosingType);
        }
        if (constructedClass == null) {
            return null;
        }
        TypeElement outerClass =
                TypesUtils.getTypeElement(
                        ((DeclaredType) constructedClass.asType()).getEnclosingType());
        if (outerClass == null) {
            return null;
        }
        TypeElement scope = enclosingType == null ? null : TypesUtils.getTypeElement(enclosingType);
        return new ThisReference(
                classOfEnclosingInstance(constructedClass, outerClass, scope).asType());
    }

    /**
     * Converts method or constructor arguments from Trees to JavaExpressions, as the CFG passes
     * them: the arguments of a variable-arity invocation that correspond to the variable-arity
     * parameter are the initializers of an {@link ArrayCreation} of the parameter's type at the
     * invocation (JLS 15.12.4.2).
     *
     * @param invocation the method or constructor invocation
     * @param method the method or constructor being invoked
     * @param argTrees the arguments to the method or constructor
     * @param enclosingType the type of the innermost class that encloses {@code invocation}, or
     *     null; see {@link #getImplicitReceiver(Element, TypeMirror)}
     * @return the arguments, as JavaExpressions
     */
    private static List<JavaExpression> argumentTreesToJavaExpressions(
            ExpressionTree invocation,
            ExecutableElement method,
            List<? extends ExpressionTree> argTrees,
            @Nullable TypeMirror enclosingType) {
        // TreeUtils.isVarargsCall is also true for a call of a signature polymorphic method, whose
        // symbol at the call is not variable-arity and whose arguments the CFG does not put into
        // an array.
        if (!method.isVarArgs() || !TreeUtils.isVarargsCall(invocation)) {
            return CollectionsPlume.mapList(argTree -> fromTree(argTree, enclosingType), argTrees);
        }
        ExecutableType invocationType =
                invocation instanceof MethodInvocationTree
                        ? TreeUtils.typeFromUse((MethodInvocationTree) invocation)
                        : TreeUtils.typeFromUse((NewClassTree) invocation);
        List<? extends TypeMirror> paramTypes = invocationType.getParameterTypes();
        int varargsIndex = paramTypes.size() - 1;
        List<JavaExpression> result = new ArrayList<>(paramTypes.size());
        for (int i = 0; i < varargsIndex; i++) {
            result.add(fromTree(argTrees.get(i), enclosingType));
        }
        List<JavaExpression> varargArgs = new ArrayList<>(argTrees.size() - varargsIndex);
        for (int i = varargsIndex; i < argTrees.size(); i++) {
            varargArgs.add(fromTree(argTrees.get(i), enclosingType));
        }
        result.add(
                new ArrayCreation(
                        paramTypes.get(varargsIndex), Collections.emptyList(), varargArgs));
        return result;
    }

    /**
     * Converts the arguments of a method or constructor invocation from Nodes to JavaExpressions,
     * as they occur in an expression that is viewpoint-adapted to the invocation: without the
     * unboxing that the CFG inserts, but with the boxing.
     *
     * @param arguments the arguments of a method or constructor invocation
     * @return the arguments, as JavaExpressions
     */
    public static List<JavaExpression> argumentNodesToJavaExpressions(List<Node> arguments) {
        return CollectionsPlume.mapList(JavaExpression::fromNodeWithoutUnboxing, arguments);
    }

    /**
     * Converts a method argument, an array initializer, or an operand of an operation or conversion
     * to a JavaExpression, ignoring the unboxing that the CFG inserts. Unless {@code node} boxes a
     * value, the result is the same as {@link #fromTree} of the corresponding tree.
     *
     * <p>Boxing is not ignored: {@code m(i)} for an {@code int i} and a parameter of a reference
     * type is {@code m(Integer.valueOf(i))}. Each evaluation can box {@code i} to another object,
     * so two calls {@code m(i)} can return different values, and a fact about the object that was
     * passed is not a fact about {@code i}. {@link #fromTree} represents the call as {@code m(i)},
     * which does not match the expression of a node.
     *
     * @param node an argument, array initializer, or operand
     * @return the internal representation of {@code node}, without unboxing
     */
    private static JavaExpression fromNodeWithoutUnboxing(Node node) {
        if (node instanceof MethodInvocationNode && !node.getInSource()) {
            MethodInvocationNode invocation = (MethodInvocationNode) node;
            ExecutableElement method = invocation.getTarget().getMethod();
            TypeElement owner = ElementUtils.enclosingTypeElement(method);
            if (owner != null && TypesUtils.isBoxedPrimitive(owner.asType())) {
                List<Node> args = invocation.getArguments();
                if (args.isEmpty() && TypesUtils.isPrimitive(method.getReturnType())) {
                    // Unboxing.
                    return fromNodeWithoutUnboxing(invocation.getTarget().getReceiver());
                }
            }
        }
        return fromNode(node);
    }
}
