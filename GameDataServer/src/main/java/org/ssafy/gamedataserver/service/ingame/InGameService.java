package org.ssafy.gamedataserver.service.ingame;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.ssafy.gamedataserver.dto.ingame.DamageDto;

@Service
public class InGameService {
	private static final String GAME_HIT_PREFIX = "game:prod:kill:";
	
	/**
	 *RedisTemplate
	 *RedisTemplate<Key:String, Value:String> 
	**/
	@Autowired
	private StringRedisTemplate redis;	
	
	public void saveRedis(DamageDto req) {
		//Key 값
		String key = String.format(GAME_HIT_PREFIX + "%s:%s",
				req.getMatchId(), req.getAttackerId());
		
		// value 저장 값
		String value = String.format("{\"matchId\":\"%s\",\"attackerId\":\"%s\", \"hitId\":\"%s\" ,\"damage\":%d,\"ts\":%d}",
				req.getMatchId(), req.getAttackerId(), req.getHitId(), req.getDamage(), System.currentTimeMillis()
				);
		
		// 요청에 TTL값이 0 존재한다면 주어진 값을, 
		// 그렇지 않다면 30초동안 Redis에 Key-Value를 보관한다.
		redis.opsForList().leftPush(key, value);
		
		long ttl = (req.getTtlSeconds()!= null && req.getTtlSeconds() > 0) ? req.getTtlSeconds() :30L;
		redis.expire(key, Duration.ofSeconds(ttl));
		
	}
	
	
	
	
}
