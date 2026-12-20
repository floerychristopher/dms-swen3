package at.technikum.indexingworker;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class IndexingListener {
    private final DocumentIndexer indexer;

    public IndexingListener(DocumentIndexer indexer) {
        this.indexer = indexer;
    }

    @RabbitListener(queues = RabbitMQConfig.INDEX_QUEUE)
    public void index(IndexRequest request) throws Exception {
        indexer.index(request.storageKey());
    }

    public record IndexRequest(String storageKey) {}
}
