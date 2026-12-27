package org.checkerframework.checker.signedness;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.interning.qual.InternedDistinct;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypeSystemError;

import javax.lang.model.type.TypeKind;

/**
 * This file contains code to special-case shifts whose result does not depend on the MSB of the
 * first argument, due to subsequent masking or casts.
 *
 * @checker_framework.manual #signedness-checker Signedness Checker
 */
public class SignednessShifts {

    /** Do not instantiate SignednessShifts. */
    private SignednessShifts() {
        throw new Error("Do not instantiate SignednessShifts");
    }

    /**
     * Returns true iff the given tree node is a mask operation (&amp; or |).
     *
     * @param tree a tree to test
     * @return true iff node is a mask operation (&amp; or |)
     */
    private static boolean isMask(Tree tree) {
        Tree.Kind kind = tree.getKind();

        return kind == Tree.Kind.AND || kind == Tree.Kind.OR;
    }

    // TODO: Return a TypeKind rather than a PrimitiveTypeTree?
    /**
     * Returns the type of a primitive cast, or null if the argument is not a cast to a primitive.
     *
     * @param tree a tree that might be a cast to a primitive
     * @return type of a primitive cast, or null if not a cast to a primitive
     */
    private static @Nullable PrimitiveTypeTree primitiveTypeCast(Tree tree) {
        if (!(tree instanceof TypeCastTree)) {
            return null;
        }

        TypeCastTree cast = (TypeCastTree) tree;
        Tree castType = cast.getType();

        Tree underlyingType;
        if (castType instanceof AnnotatedTypeTree) {
            underlyingType = ((AnnotatedTypeTree) castType).getUnderlyingType();
        } else {
            underlyingType = castType;
        }

        if (!(underlyingType instanceof PrimitiveTypeTree)) {
            return null;
        }

        return (PrimitiveTypeTree) underlyingType;
    }

    /**
     * Returns true iff the given tree is an int or long literal. Other literals, such as a char
     * literal used as a shift amount or mask, are not handled by the heuristics in this class.
     *
     * @param expr a tree to test
     * @return true iff expr is an int or long literal
     */
    private static boolean isLiteral(ExpressionTree expr) {
        return expr.getKind() == Tree.Kind.INT_LITERAL || expr.getKind() == Tree.Kind.LONG_LITERAL;
    }

    /**
     * Returns the long value of an Integer or a Long.
     *
     * @param obj either an Integer or a Long
     * @return the long value of obj
     */
    private static long getLong(Object obj) {
        return ((Number) obj).longValue();
    }

    /**
     * Returns the number of bits by which a shift moves its left operand. Java uses only the 5
     * lower order bits of the shift amount if the left operand is an int after promotion, and the 6
     * lower order bits if it is a long. For example, {@code myInt >> 32} does not move any bits.
     *
     * @param shiftTypeKind the kind of the type of the shift (INT or LONG)
     * @param shiftAmountLit the LiteralTree whose value is the shift amount
     * @return the number of bits by which the shift moves its left operand
     */
    private static long shiftDistance(TypeKind shiftTypeKind, LiteralTree shiftAmountLit) {
        long shiftAmount = getLong(shiftAmountLit.getValue());
        switch (shiftTypeKind) {
            case INT:
                return shiftAmount & 0x1F;
            case LONG:
                return shiftAmount & 0x3F;
            default:
                throw new TypeSystemError("Invalid shift type");
        }
    }

    /**
     * Returns true if the shift amount is a literal and the shift does not move any bits, as in
     * {@code myInt >> 0} or {@code myInt >> 32}. The value of such a shift is that of its left
     * operand.
     *
     * @param shiftExpr a shift expression whose type is int or long
     * @return true if the shift amount is a literal and the shift does not move any bits
     */
    /*package-private*/ static boolean isShiftByZero(BinaryTree shiftExpr) {
        ExpressionTree shiftAmountExpr = TreeUtils.withoutParens(shiftExpr.getRightOperand());
        return isLiteral(shiftAmountExpr)
                && shiftDistance(
                                TreeUtils.typeOf(shiftExpr).getKind(),
                                (LiteralTree) shiftAmountExpr)
                        == 0;
    }

    /**
     * Given a masking operation of the form {@code expr & maskLit} or {@code expr | maskLit}, where
     * expr is a right shift, return true iff the masking operation has the same result for a signed
     * and an unsigned right shift.
     *
     * <p>Let {@code distance} be the number of bits by which the shift moves its left operand,
     * which is the shift amount modulo 32 for an int and modulo 64 for a long. The two right shifts
     * can differ only in the {@code distance} most significant bits of their result. If expr is an
     * int and maskLit is a long, expr is sign-extended to a long before the mask is applied, so the
     * two shifts can also differ in the 32 additional upper bits. The mask hides all these bits if
     * they are 0 in the mask for AND, and 1 for OR. For example, for a distance of 4:
     *
     * <p>{@code ((myInt >> 4) & 0x0FFFFFFF) == ((myInt >>> 4) & 0x0FFFFFFF)}
     *
     * <p>{@code ((myInt >> 4) | 0xF0000000) == ((myInt >>> 4) | 0xF0000000)}
     *
     * <p>{@code ((myInt >> 4) | 0xFFFFFFFFF0000000L) == ((myInt >>> 4) | 0xFFFFFFFFF0000000L)}
     *
     * @param maskKind the kind of mask (AND or OR)
     * @param shiftAmountLit the LiteralTree whose value is the shift amount
     * @param maskLit the LiteralTree whose value is mask
     * @param shiftedTypeKind the kind of the type of the shift (INT or LONG)
     * @return true iff {@code distance} is 0, or all bits in which the two right shifts can differ,
     *     after promotion to the type of the masking operation, are 0 in the mask for AND, and 1
     *     for OR
     */
    private static boolean maskIgnoresMSB(
            Tree.Kind maskKind,
            LiteralTree shiftAmountLit,
            LiteralTree maskLit,
            TypeKind shiftedTypeKind) {
        long distance = shiftDistance(shiftedTypeKind, shiftAmountLit);

        // Shift of zero is a nop
        if (distance == 0) {
            return true;
        }

        // The number of most significant bits, of 64, in which the two right shifts can differ. For
        // an int shift and a long mask, they include the 32 bits added by the sign extension. For
        // an int mask, getLong extends the mask, too, so those 32 bits are copies of its sign bit,
        // which is examined anyway.
        long numBits = shiftedTypeKind == TypeKind.INT ? 32 + distance : distance;
        long mask = getLong(maskLit.getValue());
        // Shift the numBits most significant bits to become the numBits least significant bits,
        // zeroing out the rest.
        mask >>>= (64 - numBits);

        if (maskKind == Tree.Kind.AND) {
            // Check that the numBits most significant bits of the mask were 0.
            return mask == 0;
        } else if (maskKind == Tree.Kind.OR) {
            // Check that the numBits most significant bits of the mask were 1.
            return mask == (1L << numBits) - 1;
        } else {
            throw new TypeSystemError("Invalid Masking Operation");
        }
    }

    /**
     * Given a casted right shift of the form {@code (type) (baseExpr >> shiftAmount)} or {@code
     * (type) (baseExpr >>> shiftAmount)}, return true iff the expression's value is the same
     * regardless of the type of right shift (signed or unsigned). This is true if the cast discards
     * all the new bits that the right shift introduced on the left, or if the shift does not move
     * any bits.
     *
     * <p>For example, the function returns true for
     *
     * <pre>{@code (short) (myInt >> 16)}</pre>
     *
     * and for
     *
     * <pre>{@code (short) (myInt >>> 16)}</pre>
     *
     * because these two expressions are guaranteed to have the same result.
     *
     * @param shiftTypeKind the kind of the type of the shift (INT or LONG)
     * @param castTypeKind the kind of the cast target type (BYTE, CHAR, SHORT, INT, LONG, FLOAT, or
     *     DOUBLE)
     * @param shiftAmountLit the LiteralTree whose value is the shift amount
     * @return true iff the cast discards all introduced bits, or there are none
     */
    private static boolean castIgnoresMSB(
            TypeKind shiftTypeKind, TypeKind castTypeKind, LiteralTree shiftAmountLit) {

        long distance = shiftDistance(shiftTypeKind, shiftAmountLit);
        // The number of bits in the type of the shift.
        long shiftBits = shiftTypeKind == TypeKind.INT ? 32 : 64;

        // Determine number of bits in the cast type
        long castBits;
        switch (castTypeKind) {
            case BYTE:
                castBits = 8;
                break;
            case CHAR:
            case SHORT:
                castBits = 16;
                break;
            case INT:
                castBits = 32;
                break;
            case LONG:
                castBits = 64;
                break;
            case FLOAT:
            case DOUBLE:
                // The conversion may lose precision, but it preserves the difference in sign
                // between the results of the two right shifts.
                castBits = shiftBits;
                break;
            default:
                throw new TypeSystemError("Invalid cast target");
        }

        long bitsDiscarded = shiftBits - castBits;

        return distance <= bitsDiscarded || distance == 0;
    }

    /**
     * Returns true if a right shift operation, {@code >>} or {@code >>>}, is masked with a masking
     * operation of the form {@code shiftExpr & maskLit} or {@code shiftExpr | maskLit} such that
     * the mask renders the shift signedness ({@code >>} vs {@code >>>}) irrelevant by hiding the
     * bits introduced into the shift result, or because the shift does not move any bits. For
     * example, the following pairs of right shifts on {@code int i} both produce the same results
     * under any input, because of their masks:
     *
     * <p>{@code ((i >> 4) & 0x0FFFFFFF) == ((i >>> 4) & 0x0FFFFFFF)}
     *
     * <p>{@code ((i >> 4) | 0xF0000000) == ((i >>> 4) | 0xF0000000)}
     *
     * <p>That the two shifts are equivalent does not imply that the result is nonnegative.
     *
     * @param shiftExpr a right shift expression: {@code expr1 >> expr2} or {@code expr1 >>> expr2}
     * @param path the path to {@code shiftExpr}
     * @return true iff the right shift is masked such that a signed or unsigned right shift has the
     *     same effect
     */
    /*package-private*/ static boolean isMaskedShiftEitherSignedness(
            BinaryTree shiftExpr, TreePath path) {
        Pair<Tree, Tree> enclosingPair = TreePathUtil.enclosingNonParen(path);
        // enclosing immediately contains shiftExpr or a parenthesized version of shiftExpr
        Tree enclosing = enclosingPair.first;
        // enclosingChild is a child of enclosing:  shiftExpr or a parenthesized version of it.
        @SuppressWarnings("interning:assignment.type.incompatible") // comparing AST nodes
        @InternedDistinct Tree enclosingChild = enclosingPair.second;

        if (!isMask(enclosing)) {
            return false;
        }

        BinaryTree maskExpr = (BinaryTree) enclosing;
        ExpressionTree shiftAmountExpr = TreeUtils.withoutParens(shiftExpr.getRightOperand());

        // Determine which child of maskExpr leads to shiftExpr. The other one is the mask.
        ExpressionTree mask =
                maskExpr.getRightOperand() == enclosingChild
                        ? maskExpr.getLeftOperand()
                        : maskExpr.getRightOperand();

        // Strip away the parentheses from the mask if any exist
        mask = TreeUtils.withoutParens(mask);

        if (!isLiteral(shiftAmountExpr) || !isLiteral(mask)) {
            return false;
        }

        LiteralTree shiftLit = (LiteralTree) shiftAmountExpr;
        LiteralTree maskLit = (LiteralTree) mask;

        return maskIgnoresMSB(
                maskExpr.getKind(), shiftLit, maskLit, TreeUtils.typeOf(shiftExpr).getKind());
    }

    /**
     * Returns true if a right shift operation, {@code >>} or {@code >>>}, is type casted such that
     * the cast renders the shift signedness ({@code >>} vs {@code >>>}) irrelevant by discarding
     * the bits introduced into the shift result, or because the shift does not move any bits. For
     * example, the following pair of right shifts on {@code short s} both produce the same results
     * under any input, because of type casting:
     *
     * <p>{@code (byte) (s >> 8) == (byte) (s >>> 8)}
     *
     * <p>That the two shifts are equivalent does not imply that the result is nonnegative.
     *
     * @param shiftExpr a right shift expression: {@code expr1 >> expr2} or {@code expr1 >>> expr2}
     * @param path the path to {@code shiftExpr}
     * @return true iff the right shift is type casted such that a signed or unsigned right shift
     *     has the same effect
     */
    /*package-private*/ static boolean isCastedShiftEitherSignedness(
            BinaryTree shiftExpr, TreePath path) {
        // enclosing immediately contains shiftExpr or a parenthesized version of shiftExpr
        Tree enclosing = TreePathUtil.enclosingNonParen(path).first;

        PrimitiveTypeTree castPrimitiveType = primitiveTypeCast(enclosing);
        if (castPrimitiveType == null) {
            return false;
        }
        TypeKind castTypeKind = castPrimitiveType.getPrimitiveTypeKind();

        // Determine the type of the shift result
        TypeKind shiftTypeKind = TreeUtils.typeOf(shiftExpr).getKind();

        // Determine shift literal
        ExpressionTree shiftAmountExpr = TreeUtils.withoutParens(shiftExpr.getRightOperand());
        if (!isLiteral(shiftAmountExpr)) {
            return false;
        }
        LiteralTree shiftLit = (LiteralTree) shiftAmountExpr;

        boolean result = castIgnoresMSB(shiftTypeKind, castTypeKind, shiftLit);
        return result;
    }
}
