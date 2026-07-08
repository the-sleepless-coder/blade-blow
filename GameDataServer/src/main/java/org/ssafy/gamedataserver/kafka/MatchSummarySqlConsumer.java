package org.ssafy.gamedataserver.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.ssafy.gamedataserver.config.KafkaKeys;
import org.ssafy.gamedataserver.repository.MatchWeaponStatRepository;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class MatchSummarySqlConsumer {

    private static final String TOPIC = KafkaKeys.MATCH_SUMMARY;

    private final MatchWeaponStatRepository repository;
    private final ObjectMapper objectMapper;

    // matchSummary 원본을 MySQL에 저장.
    // weaponStats 배열을 무기당 1행으로 펼쳐서 (matchId, userId, weapon) 기준 INSERT IGNORE 한다.
    @KafkaListener(topics = TOPIC, groupId = "match-summary-sql-group", containerFactory = "batchFactory")
    public void consume(List<ConsumerRecord<String, String>> records) {
        int rows = 0;

        for (ConsumerRecord<String, String> record : records) {
            try {
                JsonNode node = objectMapper.readTree(record.value());

                int matchId = node.get("matchId").asInt(0);
                int userId = node.get("userId").asInt(0);

                JsonNode statsNode = node.get("weaponStats");
                if (statsNode == null || !statsNode.isArray()) {
                    log.warn("match-summary-sql-group: no weaponStats in record offset={}", record.offset());
                    continue;
                }

                for (JsonNode w : statsNode) {
                    String weapon = w.get("weapon").asText(null);
                    int shotsFired = w.get("shotsFired").asInt(0);
                    repository.insertIgnore(matchId, userId, weapon, shotsFired);
                    rows++;
                }

            } catch (Exception e) {
                log.error("match-summary-sql-group: failed to parse record offset={} value={}",
                        record.offset(), record.value(), e);
            }
        }

        if (rows > 0) {
            log.info("match-summary-sql-group: inserted {} rows", rows);
        }
    }
}
