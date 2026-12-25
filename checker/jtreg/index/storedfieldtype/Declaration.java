import org.checkerframework.common.value.qual.IntRange;

class Declaration {
    final @IntRange(from = 0, to = 255) int field = 3;
}
