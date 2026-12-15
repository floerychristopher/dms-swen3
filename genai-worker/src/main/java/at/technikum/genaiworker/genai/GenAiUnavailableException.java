package at.technikum.genaiworker.genai;

/** Vorübergehender Fehler (Timeout, Rate-Limit, Server-Fehler): die Anfrage wird später wiederholt. */
public class GenAiUnavailableException extends RuntimeException {
    public GenAiUnavailableException(String message, Exception cause) {
        super(message, cause);
    }
}
