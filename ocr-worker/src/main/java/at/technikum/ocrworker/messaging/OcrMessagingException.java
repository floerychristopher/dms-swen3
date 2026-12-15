package at.technikum.ocrworker.messaging;

public class OcrMessagingException extends RuntimeException {
    public OcrMessagingException(String message, Exception cause) {
        super(message, cause);
    }
}
