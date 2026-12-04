package org.checkerframework.framework.source;

/**
 * A note that explains a diagnostic. A note passed as an argument to {@link
 * SourceChecker#reportError} or {@link SourceChecker#reportWarning} is not an argument of the
 * message format: it is appended to the message text on a line of its own, and it is not one of the
 * arguments that {@code -Adetailedmsgtext} prints. With {@code -Anomsgtext}, it is not printed.
 */
public final class DiagnosticNote {

    /** An object whose {@code toString()} method returns the text of the note. */
    private final Object text;

    /**
     * Creates a note.
     *
     * @param text an object whose {@code toString()} method returns the text of the note; it is
     *     evaluated only when the note is printed
     */
    public DiagnosticNote(Object text) {
        this.text = text;
    }

    @Override
    public String toString() {
        return text.toString();
    }
}
