package at.technikum.dms.entity;

/** Stand der automatischen Zusammenfassung. Dokumente ohne PDF haben keinen Status (null). */
public enum SummaryStatus {
    PENDING,
    COMPLETED,
    FAILED
}
