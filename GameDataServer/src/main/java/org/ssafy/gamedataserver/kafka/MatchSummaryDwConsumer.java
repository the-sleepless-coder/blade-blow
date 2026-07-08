package org.ssafy.gamedataserver.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.ssafy.gamedataserver.config.KafkaKeys;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class MatchSummaryDwConsumer {

    private static final String TOPIC = KafkaKeys.MATCH_SUMMARY;
    // ts는 DDL의 DEFAULT now()로 채워짐 (consume 시각 ≈ 경기 종료시각)
    private static final String INSERT_SQL =
            "INSERT INTO game_dw.match_weapon_stats (matchId, userId, weapon, shotsFired) "
          + "VALUES (?, ?, ?, ?)";

    private final JdbcTemplate clickHouse;
    private final ObjectMapper objectMapper;

    public MatchSummaryDwConsumer(@Qualifier("clickHouseJdbcTemplate") JdbcTemplate clickHouse,
                                  ObjectMapper objectMapper) {
        this.clickHouse = clickHouse;
        this.objectMapper = objectMapper;
    }

    // matchSummary를 ClickHouse match_weapon_stats에 무기당 1행으로 배치 INSERT.
    @KafkaListener(topics = TOPIC, groupId = "match-summary-dw-group", containerFactory = "batchFactory")
    public void consume(List<ConsumerRecord<String, String>> records) {
        List<Object[]> batch = new ArrayList<>();

        for (ConsumerRecord<String, String> record : records) {
            try {
                JsonNode node = objectMapper.readTree(record.value());

                int matchId = node.get("matchId").asInt(0);
                int userId = node.get("userId").asInt(0);

                JsonNode statsNode = node.get("weaponStats");
                if (statsNode == null || !statsNode.isArray()) {
                    log.warn("match-summary-dw-group: no weaponStats in record offset={}", record.offset());
                    continue;
                }

                for (JsonNode w : statsNode) {
                    batch.add(new Object[] {
                            matchId,
                            userId,
                            w.get("weapon").asText(""),
                            w.get("shotsFired").asInt(0)
                    });
                }

            } catch (Exception e) {
                log.error("match-summary-dw-group: failed to parse record offset={} value={}",
                        record.offset(), record.value(), e);
            }
        }

        if (!batch.isEmpty()) {
            clickHouse.batchUpdate(INSERT_SQL, batch);
            log.info("match-summary-dw-group: inserted {} rows into ClickHouse match_weapon_stats", batch.size());
        }
    }
}
