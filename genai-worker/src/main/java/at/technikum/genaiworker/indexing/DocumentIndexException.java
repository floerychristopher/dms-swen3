package at.technikum.genaiworker.indexing;

public class DocumentIndexException extends RuntimeException {
    public DocumentIndexException(String message, Exception cause) {
        super(message, cause);
    }
}
