package org.ssafy.gamedataserver.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.ssafy.gamedataserver.config.KafkaKeys;
import org.ssafy.gamedataserver.entity.ingame.DamageEvent;
import org.ssafy.gamedataserver.repository.DamageEventRepository;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class DamageEventSqlConsumer {

    private static final String TOPIC = KafkaKeys.DAMAGE_EVENTS;

    private final DamageEventRepository damageEventRepository;
    private final ObjectMapper objectMapper;

    // 배치 단위로 SQL에 삽입
    // 100개가 모이거나 10초 마다 배치 단위로 삽입한다.
    @KafkaListener(topics = TOPIC, groupId = "sql-group", containerFactory = "batchFactory")
    public void consume(List<ConsumerRecord<String, String>> records) {
        List<DamageEvent> batch = new ArrayList<>();

        for (ConsumerRecord<String, String> record : records) {
            try {
                JsonNode node = objectMapper.readTree(record.value());

                batch.add(DamageEvent.builder()
                        .matchId(node.get("matchId").asInt(0))
                        .attackerId(node.get("attackerId").asInt(0))
                        .hitId(node.get("hitId").asInt(0))
                        .damage(node.get("damage").asInt(0))
                        .weapon(node.get("weapon").asText(null))
                        .build());

            } catch (Exception e) {
                log.error("sql-group: failed to parse record offset={} value={}", record.offset(), record.value(), e);
            }
        }

        if (!batch.isEmpty()) {
            damageEventRepository.saveAll(batch);
            log.info("sql-group: inserted {} rows", batch.size());
        }
    }
}
