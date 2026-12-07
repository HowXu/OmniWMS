package cn.howxu.omniwms.search.service;

import java.io.IOException;
import java.lang.System.Logger;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import jakarta.annotation.PostConstruct;
import tools.jackson.databind.JsonNode;

@Service
public class EventIndex {
    private static final String INDEX = "/wms-events-v1";
    private final RestClient es;

    public EventIndex(@Value("${search.es-url}") String url) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(3000);
        this.es = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    @PostConstruct
    public void ensureIndex() throws IOException {
        try {
            es.head().uri(INDEX).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound missing) {
            var mapping = new ClassPathResource("elasticsearch/events-v1.json")
                    .getContentAsString(StandardCharsets.UTF_8);
            es.put().uri(INDEX).contentType(MediaType.APPLICATION_JSON).body(mapping).retrieve().toBodilessEntity();
        }
    }

    public void put(UUID eventId, String payload) {
        es.put().uri(INDEX + "/_doc/{id}", eventId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload).retrieve().toBodilessEntity();
    }

    public record Timeline(
            List<JsonNode> events,
            long total,
            Map<String, Long> exceptionCounts) {
    }

    public Timeline search(long warehouseId, Long orderId, Instant from, Instant to, String q) {
        var filters = new ArrayList<Map<String, Object>>();
        filters.add(Map.of("term", Map.of("warehouseId", Long.toString(warehouseId))));
        if (orderId != null) {
            filters.add(Map.of("term", Map.of("orderId", orderId.toString())));
        }

        var range = new LinkedHashMap<String, String>();
        if (from != null)
            range.put("gte", from.toString());
        if (to != null)
            range.put("lt", to.toString());
        if (!range.isEmpty()) {
            filters.add(Map.of("range", Map.of("occurredAt", range)));
        }

        if (q != null && !q.isBlank()) {
            filters.add(Map.of("match", Map.of("description", q.strip())));
        }

        // 手搓Json Java你还是等死吧
        var body = Map.of(
                "size", 100,
                "track_total_hits", true,
                "query", Map.of("bool", Map.of("filter", filters)),
                "sort", List.of(Map.of("occurredAt", "asc"), Map.of("eventId", "asc")),
                "aggs", Map.of("codes", Map.of("terms", Map.of("field", "exceptionCode", "size", 20))));
        var result = es.post().uri(INDEX + "/_search").contentType(MediaType.APPLICATION_JSON).body(body).retrieve()
                .body(JsonNode.class);
        var hits = result.required("hits");
        var events = new ArrayList<JsonNode>();
        hits.required("hits").forEach(hit -> events.add(hit.required("_source")));
        var counts = new LinkedHashMap<String, Long>();
        result.required("aggregations").required("codes").required("buckets").forEach(
                bucket -> counts.put(bucket.required("key").asString(), bucket.required("doc_count").asLong()));
        return new Timeline(events, hits.required("total").required("value").asLong(), counts);
    }

}
