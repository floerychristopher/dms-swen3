package at.technikum.dms.service;

import at.technikum.dms.dto.DocumentRequest;
import at.technikum.dms.dto.DocumentResponse;
import at.technikum.dms.entity.Document;
import at.technikum.dms.entity.DocumentCollection;
import at.technikum.dms.entity.SummaryStatus;
import at.technikum.dms.exception.ResourceNotFoundException;
import at.technikum.dms.mapper.DocumentMapper;
import at.technikum.dms.messaging.DocumentCreatedMessage;
import at.technikum.dms.repository.CollectionRepository;
import at.technikum.dms.repository.DocumentRepository;
import at.technikum.dms.repository.DocumentOutboxRepository;
import at.technikum.dms.search.DocumentSearchIndex;
import at.technikum.dms.storage.DocumentStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DocumentService {

    static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id").descending());

    private final DocumentRepository documentRepository;
    private final CollectionRepository collectionRepository;
    private final DocumentMapper documentMapper;
    private final DocumentOutboxRepository outbox;
    private final DocumentStorage storage;
    private final DocumentSearchIndex searchIndex;

    public List<DocumentResponse> getAllDocuments() {
        return documentRepository.findAllBy(NEWEST_FIRST).stream()
                .map(documentMapper::toResponse)
                .toList();
    }

    /** Volltextsuche, beste Treffer zuerst. Die Daten kommen aus der Datenbank, Elasticsearch liefert nur die IDs. */
    public List<DocumentResponse> searchDocuments(String query) {
        List<Long> ids = searchIndex.search(query);
        Map<Long, Document> documents = documentRepository.findAllByIdIn(ids).stream()
                .collect(Collectors.toMap(Document::getId, Function.identity()));
        log.info("Search found {} document(s)", documents.size());
        return ids.stream()
                .map(documents::get)
                .filter(Objects::nonNull) // inzwischen gelöscht
                .map(documentMapper::toResponse)
                .toList();
    }

    public DocumentResponse getDocument(Long id) {
        return documentMapper.toResponse(findDocumentOrThrow(id));
    }

    @Transactional
    public DocumentResponse createDocument(DocumentRequest request) {
        return createDocument(request, null);
    }

    @Transactional
    public DocumentResponse createDocument(DocumentRequest request, MultipartFile file) {
        Document document = documentMapper.toEntity(request);
        document.setCollection(resolveCollection(request.collectionId()));
        if (file != null) {
            document.setStorageKey(storage.store(file));
            document.setSummaryStatus(SummaryStatus.PENDING);
        }

        Document savedDocument = documentRepository.save(document);
        outbox.save(new DocumentCreatedMessage(savedDocument.getId(), savedDocument.getTitle(),
                savedDocument.getStorageKey()));
        searchIndex.updateAfterCommit(savedDocument.getId(), savedDocument.getTitle(), savedDocument.getDescription());

        return documentMapper.toResponse(savedDocument);
    }

    @Transactional
    public DocumentResponse updateDocument(Long id, DocumentRequest request) {
        Document document = findDocumentOrThrow(id);
        documentMapper.updateEntity(document, request);
        document.setCollection(resolveCollection(request.collectionId()));
        searchIndex.updateAfterCommit(id, document.getTitle(), document.getDescription());
        return documentMapper.toResponse(documentRepository.save(document));
    }

    @Transactional
    public void deleteDocument(Long id) {
        Document document = findDocumentOrThrow(id);
        documentRepository.delete(document);
        searchIndex.removeAfterCommit(id);
        if (document.getStorageKey() != null) {
            storage.removeAfterCommit(document.getStorageKey());
        }
    }

    /** Wird aufgerufen, sobald der GenAI-Worker (oder bei OCR-Fehlern der OCR-Worker) ein Ergebnis meldet. */
    @Transactional
    public void storeSummary(Long documentId, SummaryStatus status, String summary) {
        if (documentRepository.updateSummary(documentId, status, summary) == 0) {
            log.info("Ignoring summary for deleted document {}", documentId);
            // Der Worker kann den Text nach dem Löschen noch indiziert haben
            searchIndex.removeAfterCommit(documentId);
            return;
        }
        log.info("Stored summary for document {} (status: {})", documentId, status);
    }

    Document findDocumentOrThrow(Long id) {
        return documentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Document", id));
    }

    private DocumentCollection resolveCollection(Long collectionId) {
        if (collectionId == null) {
            return null;
        }
        return collectionRepository.findById(collectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Collection", collectionId));
    }
}
