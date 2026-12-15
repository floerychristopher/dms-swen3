package at.technikum.dms.search;

public class DocumentSearchException extends RuntimeException {
    public DocumentSearchException(String message, Exception cause) {
        super(message, cause);
    }
}
