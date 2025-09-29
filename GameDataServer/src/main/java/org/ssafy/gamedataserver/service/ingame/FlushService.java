package org.ssafy.gamedataserver.service.ingame;
import java.nio.charset.StandardCharsets;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class FlushService {

  private static final String PREFIX = "game:prod:kill:"; // game:prod:hit:{matchId}:{attackerId}
  private final StringRedisTemplate redis;
  private final MongoTemplate mongo;
  private final ObjectMapper om = new ObjectMapper();

  public FlushService(StringRedisTemplate redis, MongoTemplate mongo) {
    this.redis = redis; this.mongo = mongo;
  }

  @Scheduled(fixedDelay = 10000)
  public void flush() {
	  // 모든 game:prod:hit: => prefix 가져오기
	  redis.execute((RedisConnection conn) -> {
          ScanOptions options = ScanOptions.scanOptions()
                  .match(PREFIX + "*")
                  .count(10000)
                  .build();
          // Redis의 key에서 value(JSON) 추출.
          try (Cursor<byte[]> cur = conn.scan(options)) {
              while (cur.hasNext()) {
                  String key = new String(cur.next(), StandardCharsets.UTF_8);
                  String json = redis.opsForValue().get(key);
                  if (json == null) continue;

		          JsonNode node = om.readTree(json);
		          var doc = new org.bson.Document()
		            .append("matchId",     node.get("matchId").asText(null))
		            .append("attackerId",  node.get("attackerId").asText(null))
		            .append("hitId",       node.get("hitId").asText(null))
		            .append("damage",      node.get("damage").asInt(0))
		            .append("ts",          java.time.Instant.now()); // 또는 DTO에 있으면 그걸 사용
		
		          mongo.insert(doc, "kill_events");   // ✅ append-only 저장
		          redis.delete(key);                  // 성공 후 정리(또는 TTL에 맡기기)
		          
		          System.out.println("All Redis keys deleted");
        }
              System.out.println("All data inserted to MongoDB");
     
      } catch (Exception e) { /* log */ }
      return null;
    });
  }
}
