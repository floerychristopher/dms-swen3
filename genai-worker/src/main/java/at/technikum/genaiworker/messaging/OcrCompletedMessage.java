package at.technikum.genaiworker.messaging;

/** Gegenstück zur Nachricht im OCR-Worker (gleiche Feldnamen → gleiches JSON). */
public record OcrCompletedMessage(Long documentId, String text) {
}
