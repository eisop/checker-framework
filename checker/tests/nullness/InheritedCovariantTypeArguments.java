// Tests that a class or interface may inherit several types of a generic interface with covariant
// type parameters only if any two of them are comparable: one is a subtype of the other. The order
// of the supertypes does not matter. This tests the declarations, not which of these types an
// expression of the class or interface has as the generic interface.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.Covariant;

class InheritedCovariantTypeArguments {
    @Covariant({0, 1})
    interface Pair<A extends @Nullable Object, B extends @Nullable Object> {}

    interface Wide extends Pair<@Nullable String, @Nullable String> {}

    interface Left extends Pair<String, @Nullable String> {}

    interface Right extends Pair<@Nullable String, String> {}

    interface Narrow extends Pair<String, String> {}

    // Wide is comparable with Left and with Right, but Left and Right are incomparable.

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface WideLeftRight extends Wide, Left, Right {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface WideRightLeft extends Wide, Right, Left {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface LeftWideRight extends Left, Wide, Right {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface LeftRightWide extends Left, Right, Wide {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface RightWideLeft extends Right, Wide, Left {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface RightLeftWide extends Right, Left, Wide {}

    // Narrow is a subtype of Left and of Right, but Left and Right are still incomparable.

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface NarrowLeftRight extends Narrow, Left, Right {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface NarrowRightLeft extends Narrow, Right, Left {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface LeftNarrowRight extends Left, Narrow, Right {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface LeftRightNarrow extends Left, Right, Narrow {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface RightNarrowLeft extends Right, Narrow, Left {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface RightLeftNarrow extends Right, Left, Narrow {}

    // Any two of these are comparable.

    interface WideLeftNarrow extends Wide, Left, Narrow {}

    interface WideNarrowLeft extends Wide, Narrow, Left {}

    interface LeftWideNarrow extends Left, Wide, Narrow {}

    interface LeftNarrowWide extends Left, Narrow, Wide {}

    interface NarrowWideLeft extends Narrow, Wide, Left {}

    interface NarrowLeftWide extends Narrow, Left, Wide {}

    // A direct supertype inherits several comparable types, one of which conflicts with a type that
    // another direct supertype inherits.

    interface WideLeft extends Wide, Left {}

    interface LeftWide extends Left, Wide {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface DiamondWideLeftRight extends WideLeft, Right {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface DiamondRightWideLeft extends Right, WideLeft {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface DiamondLeftWideRight extends LeftWide, Right {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface DiamondRightLeftWide extends Right, LeftWide {}

    interface DiamondNarrow extends WideLeft, Narrow {}

    interface NarrowDiamond extends Narrow, LeftWide {}

    // The conflict is only reported at the declaration of the supertype.

    interface SubWide extends WideLeftRight, Wide {}

    interface SubNarrow extends Narrow, LeftRightWide {}

    interface SubRight extends Right, WideLeftRight {}
}
