//package org.ssafy.gamedataserver.service.ingame;
//
//import java.nio.charset.StandardCharsets;
//
//import org.springframework.data.redis.connection.RedisConnection;
//import org.springframework.data.redis.core.Cursor;
//import org.springframework.data.redis.core.ScanOptions;
//import org.springframework.data.redis.core.StringRedisTemplate;
//import org.springframework.scheduling.annotation.Scheduled;
//
//import com.fasterxml.jackson.databind.JsonNode;
//import com.fasterxml.jackson.databind.ObjectMapper;
//
//import jakarta.transaction.Transactional;
//
//public class FlushService_backup {
//    private static final String PREFIX = "game:prod:hit:";
//    private final StringRedisTemplate redis;
//    private final HitMapper mapper;              // ✅ MyBatis Mapper
//    private final ObjectMapper om = new ObjectMapper();
//    public FlushService(StringRedisTemplate redis, HitMapper mapper) {
//        this.redis = redis;
//        this.mapper = mapper;
//    }
//
//    @Scheduled(fixedDelay = 5000)
//    @Transactional  // 배치 반영 단위 트랜잭션 (원하면 제거/조절)
//    public void flush() {
//        redis.execute((RedisConnection conn) -> {
//            ScanOptions options = ScanOptions.scanOptions()
//                    .match(PREFIX + "*")
//                    .count(1000)
//                    .build();
//            try (Cursor<byte[]> cur = conn.scan(options)) {
//                while (cur.hasNext()) {
//                    String key = new String(cur.next(), StandardCharsets.UTF_8);
//                    String value = redis.opsForValue().get(key);
//                    if (value == null) continue;
//
//                    try {
//                        JsonNode node = om.readTree(value);
//                        String matchId    = text(node, "matchId");
//                        String attackerId = text(node, "attackerId");
//                        long damage       = node.path("damage").asLong(0);
//
//                        // ✅ MyBatis upsert 호출
//                        mapper.upsertDamage(matchId, attackerId, damage);
//
//                        // 성공 시 Redis 정리(삭제 or 초기화)
//                        redis.delete(key);
//                    } catch (Exception parseEx) {
//                        // 파싱 실패: 남겨두고 다음 라운드 재시도, 또는 DLQ 등 정책
//                    }
//                }
//            } catch (Exception e) {
//                // 로깅
//            }
//            return null;
//        });
//    }
//
//    private static String text(JsonNode n, String f) {
//        return n.hasNonNull(f) ? n.get(f).asText() : null;
//    }
//	
//}
//
//
//
