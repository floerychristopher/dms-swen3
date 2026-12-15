package at.technikum.genaiworker.genai;

/** Dauerhafter Fehler: eine Wiederholung derselben Anfrage würde wieder scheitern (z.B. ungültiger API-Key). */
public class GenAiRequestException extends RuntimeException {
    public GenAiRequestException(String message) {
        super(message);
    }
}
