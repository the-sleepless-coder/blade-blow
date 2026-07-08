package org.ssafy.gamedataserver.controller.ingame;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.ssafy.gamedataserver.dto.ingame.DamageDto;
import org.ssafy.gamedataserver.dto.ingame.MatchSummaryDto;
import org.ssafy.gamedataserver.service.ingame.KillEventKafkaService;

@RestController
@RequestMapping("/api/ingame/v2")
@RequiredArgsConstructor
public class InGameControllerV2 {

    private final KillEventKafkaService kafkaService;

    @PostMapping("/damage-events")
    @Operation(summary = "데미지 이벤트 Kafka 발행", description = "세션 검증 후 Kafka game.damage.events 토픽으로 발행")
    public ResponseEntity<?> postKillEvent(@RequestBody DamageDto dto) {
        boolean published = kafkaService.publish(dto);
        if (published) {
            return ResponseEntity.ok("Published to Kafka");
        }
        return ResponseEntity.status(HttpStatus.NO_CONTENT).body("Session not found");
    }

    @PostMapping("/matchSummary")
    @Operation(summary = "매치 요약 Kafka 발행", description = "세션 검증 후 Kafka game.match.summary 토픽으로 발행")
    public ResponseEntity<?> postMatchSummary(@RequestBody MatchSummaryDto dto) {
        boolean published = kafkaService.publishMatchSummary(dto);
        if (published) {
            return ResponseEntity.ok("Published to Kafka");
        }
        return ResponseEntity.status(HttpStatus.NO_CONTENT).body("Session not found");
    }
}
