package at.technikum.genaiworker.messaging;

/** Ergebnis für den REST-Server. Bei FAILED ist summary null. */
public record SummaryResultMessage(Long documentId, Status status, String summary) {

    public enum Status { COMPLETED, FAILED }

    public static SummaryResultMessage completed(Long documentId, String summary) {
        return new SummaryResultMessage(documentId, Status.COMPLETED, summary);
    }

    public static SummaryResultMessage failed(Long documentId) {
        return new SummaryResultMessage(documentId, Status.FAILED, null);
    }
}
