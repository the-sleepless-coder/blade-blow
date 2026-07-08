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

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class DamageEventDwConsumer {

    private static final String TOPIC = KafkaKeys.DAMAGE_EVENTS;
    private static final String INSERT_SQL =
            "INSERT INTO game_dw.damage_events (matchId, attackerId, hitId, damage, weapon, ts) "
          + "VALUES (?, ?, ?, ?, ?, ?)";

    private final JdbcTemplate clickHouse;
    private final ObjectMapper objectMapper;

    public DamageEventDwConsumer(@Qualifier("clickHouseJdbcTemplate") JdbcTemplate clickHouse,
                                 ObjectMapper objectMapper) {
        this.clickHouse = clickHouse;
        this.objectMapper = objectMapper;
    }

    // damage 원본을 ClickHouse damage_events에 배치 INSERT.
    // INSERT 시 MV(damage_match_user_weapon_mv)가 경기 단위로 자동 롤업한다.
    @KafkaListener(topics = TOPIC, groupId = "dw-group", containerFactory = "batchFactory")
    public void consume(List<ConsumerRecord<String, String>> records) {
        List<Object[]> batch = new ArrayList<>();

        for (ConsumerRecord<String, String> record : records) {
            try {
                JsonNode node = objectMapper.readTree(record.value());

                long epochMillis = node.hasNonNull("timeStamp") && node.get("timeStamp").asLong() > 0
                        ? node.get("timeStamp").asLong()
                        : Instant.now().toEpochMilli();

                String weapon = node.get("weapon").asText(null);

                batch.add(new Object[] {
                        node.get("matchId").asInt(0),
                        node.get("attackerId").asInt(0),
                        node.get("hitId").asInt(0),
                        node.get("damage").asInt(0),
                        weapon != null ? weapon : "",
                        new Timestamp(epochMillis)
                });

            } catch (Exception e) {
                log.error("dw-group: failed to parse record offset={} value={}",
                        record.offset(), record.value(), e);
            }
        }

        if (!batch.isEmpty()) {
            clickHouse.batchUpdate(INSERT_SQL, batch);
            log.info("dw-group: inserted {} rows into ClickHouse damage_events", batch.size());
        }
    }
}