package at.technikum.ocrworker.messaging;

/** Wird nach erfolgreicher Texterkennung mit dem erkannten Text verschickt. */
public record OcrCompletedMessage(Long documentId, String text) {
}
