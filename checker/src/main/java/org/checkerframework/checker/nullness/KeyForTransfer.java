package org.checkerframework.checker.nullness;

import org.checkerframework.framework.flow.CFAbstractTransfer;

/**
 * The transfer function of the Map Key Checker. The contracts of {@code java.util.Map.put} and
 * {@code java.util.Map.containsKey} in the annotated JDK add a {@code @KeyFor} annotation to the
 * key.
 */
public class KeyForTransfer extends CFAbstractTransfer<KeyForValue, KeyForStore, KeyForTransfer> {

    /**
     * Creates a new KeyForTransfer.
     *
     * @param analysis the analysis
     */
    public KeyForTransfer(KeyForAnalysis analysis) {
        super(analysis);
    }
}
