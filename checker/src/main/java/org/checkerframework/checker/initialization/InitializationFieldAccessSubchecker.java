package org.checkerframework.checker.initialization;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.nullness.NullnessChecker;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.FullyQualifiedName;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.framework.source.DiagMessage;
import org.checkerframework.framework.source.SupportedOptions;

import java.util.List;
import java.util.Map;

/**
 * Part of the freedom-before-commitment type system.
 *
 * <p>This checker does not actually do any type checking. It exists to provide its parent checker
 * (the {@link InitializationChecker#getTargetCheckerClass()}) with declared initialization
 * qualifiers via the {@link InitializationFieldAccessTreeAnnotator}.
 *
 * <p>Additionally, this checker performs the flow-sensitive type refinement for the fbc type
 * system, which is necessary to avoid reporting follow-up errors related to initialization (see the
 * AssignmentDuringInitialization test case). To avoid performing the same type refinement twice,
 * the InitializationChecker performs no refinement, instead reusing the results from this checker.
 *
 * @see InitializationChecker
 */
@SupportedOptions({"assumeInitialized"})
public class InitializationFieldAccessSubchecker extends BaseTypeChecker {

    /** Default constructor for InitializationFieldAccessSubchecker. */
    public InitializationFieldAccessSubchecker() {}

    @Override
    protected void addOptionsForMode(String mode, Map<String, String> activeOptions) {
        super.addOptionsForMode(mode, activeOptions);
        switch (mode) {
            case NullnessChecker.MODE_JSPECIFY:
                activeOptions.putIfAbsent("assumeInitialized", null);
                break;
            default:
                break;
        }
    }

    /**
     * Also handle {@code AnnotatedFor} annotations for the {@link InitializationChecker}. See
     * {@link InitializationChecker#getUpstreamCheckerNames()} and the two implementations should be
     * kept in sync.
     */
    @Override
    public List<@FullyQualifiedName String> getUpstreamCheckerNames() {
        if (upstreamCheckerNames == null) {
            super.getUpstreamCheckerNames();
            upstreamCheckerNames.add(InitializationChecker.class.getName());
        }
        return upstreamCheckerNames;
    }

    // Suppress all errors and warnings, since they are also reported by the InitializationChecker

    @Override
    public void reportError(
            @Nullable Object source, @CompilerMessageKey String messageKey, Object... args) {
        // do nothing
    }

    @Override
    public void reportWarning(
            @Nullable Object source, @CompilerMessageKey String messageKey, Object... args) {
        // do nothing
    }

    @Override
    public void report(@Nullable Object source, DiagMessage d) {
        // do nothing
    }
}
