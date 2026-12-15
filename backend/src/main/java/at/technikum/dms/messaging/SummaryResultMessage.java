package at.technikum.dms.messaging;

import at.technikum.dms.entity.SummaryStatus;

/** Gegenstück zur Nachricht im GenAI-Worker (gleiche Feldnamen → gleiches JSON). */
public record SummaryResultMessage(Long documentId, SummaryStatus status, String summary) {
}
