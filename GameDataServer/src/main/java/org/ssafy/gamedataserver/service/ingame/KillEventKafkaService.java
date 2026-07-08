package org.ssafy.gamedataserver.service.ingame;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.ssafy.gamedataserver.config.KafkaKeys;
import org.ssafy.gamedataserver.dto.ingame.DamageDto;
import org.ssafy.gamedataserver.dto.ingame.MatchSummaryDto;

@Slf4j
@Service
@RequiredArgsConstructor
public class KillEventKafkaService {

    private static final String TOPIC = KafkaKeys.DAMAGE_EVENTS;

    private final StringRedisTemplate redis;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public boolean publish(DamageDto dto) {
        // 공격자와 피격자 모두 존재할 때만, 
        // 데미지를 가했다는 kafka 이벤트를 발행한다. 
        boolean hasKey = redis.hasKey("user:" + dto.getAttackerId() + ":sessions")
                      || redis.hasKey("user:" + dto.getHitId() + ":sessions");

        if (!hasKey) {
            log.debug("Session not found for attacker={} hit={}", dto.getAttackerId(), dto.getHitId());
            return false;
        }

        try {
            String payload = objectMapper.writeValueAsString(dto);
            kafkaTemplate.send(TOPIC, payload);
            return true;
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize kill event: {}", dto, e);
            return false;
        }
    }

    public boolean publishMatchSummary(MatchSummaryDto dto) {
        // 매치 종료 시 해당 유저가 로그인 중일 때만 발행한다.
        boolean hasKey = redis.hasKey("user:" + dto.getUserId() + ":sessions");

        if (!hasKey) {
            log.debug("Session not found for user={}", dto.getUserId());
            return false;
        }

        try {
            String payload = objectMapper.writeValueAsString(dto);
            kafkaTemplate.send(KafkaKeys.MATCH_SUMMARY, payload);
            return true;
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize match summary: {}", dto, e);
            return false;
        }
    }
}
