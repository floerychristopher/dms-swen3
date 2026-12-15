package at.technikum.genaiworker.messaging;

public class SummaryMessagingException extends RuntimeException {
    public SummaryMessagingException(String message, Exception cause) {
        super(message, cause);
    }
}
