package org.ssafy.gamedataserver.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.ssafy.gamedataserver.config.KafkaKeys;
import org.ssafy.gamedataserver.config.MongoKeys;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class KillEventMongoConsumer {

    private static final String TOPIC = KafkaKeys.DAMAGE_EVENTS;
    private static final String COLLECTION = MongoKeys.DAMAGE_EVENTS;

    private final MongoTemplate mongo;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = TOPIC, groupId = "mongo-group", containerFactory = "batchFactory")
    public void consume(List<ConsumerRecord<String, String>> records) {
        List<Document> batch = new ArrayList<>();

        for (ConsumerRecord<String, String> record : records) {
            try {
                JsonNode node = objectMapper.readTree(record.value());

                long epochMillis = node.hasNonNull("timeStamp") && node.get("timeStamp").asLong() > 0
                        ? node.get("timeStamp").asLong()
                        : Instant.now().toEpochMilli();

                batch.add(new Document()
                        .append("matchId",    node.get("matchId").asInt(0))
                        .append("attackerId", node.get("attackerId").asInt(0))
                        .append("hitId",      node.get("hitId").asInt(0))
                        .append("damage",     node.get("damage").asInt(0))
                        .append("weapon",     node.get("weapon").asText(null))
                        .append("ts",         Date.from(Instant.ofEpochMilli(epochMillis))));

            } catch (Exception e) {
                log.error("mongo-group: failed to parse record offset={} value={}", record.offset(), record.value(), e);
            }
        }

        if (!batch.isEmpty()) {
            mongo.insert(batch, COLLECTION);
            log.info("mongo-group: inserted {} documents", batch.size());
        }
    }
}
