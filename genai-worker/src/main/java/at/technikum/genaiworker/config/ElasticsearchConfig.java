package at.technikum.genaiworker.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class ElasticsearchConfig {

    @Bean
    public RestClient.Builder elasticsearchRestClientBuilder(@Value("${dms.elasticsearch.url}") String url) {
        var requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder()
                // Elasticsearch spricht kein HTTP/2
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build());
        requestFactory.setReadTimeout(Duration.ofSeconds(30));
        return RestClient.builder().baseUrl(url).requestFactory(requestFactory);
    }
}
