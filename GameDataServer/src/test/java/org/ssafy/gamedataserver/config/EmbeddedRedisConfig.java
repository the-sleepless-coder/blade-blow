package org.ssafy.gamedataserver.config;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import redis.embedded.RedisServer;

import java.io.IOException;

/**
 * 테스트용 Embedded Redis 서버
 *
 * 테스트 실행 시 자동으로 Redis 서버를 시작하고 종료합니다.
 * Redis를 따로 실행할 필요가 없습니다.
 */
@Slf4j
@Profile("test")
@Configuration
public class EmbeddedRedisConfig {

    @Value("${spring.data.redis.port}")
    private int redisPort;

    private RedisServer redisServer;

    @PostConstruct
    public void startRedis() throws IOException {
        try {
            redisServer = new RedisServer(redisPort);
            redisServer.start();
            log.info("✅ Embedded Redis 서버 시작됨 (포트: {})", redisPort);
        } catch (Exception e) {
            log.error("❌ Embedded Redis 시작 실패: {}", e.getMessage());
            throw new RuntimeException("Embedded Redis 시작 실패", e);
        }
    }

    @PreDestroy
    public void stopRedis() {
        if (redisServer != null && redisServer.isActive()) {
            redisServer.stop();
            log.info("✅ Embedded Redis 서버 종료됨");
        }
    }
}
