import javax.annotation.processing.SupportedAnnotationTypes;

/** A {@link RecordingProcessor} that supports only {@code @Deprecated}. */
@SupportedAnnotationTypes("java.lang.Deprecated")
public class SelectiveProcessor extends RecordingProcessor {}
