package org.ssafy.gamedataserver.service.ingame;

import java.time.Duration;
import java.util.List;

import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.ArrayOperators;
import org.springframework.data.mongodb.core.aggregation.DateOperators;
import org.springframework.data.mongodb.core.aggregation.StringOperators;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.ssafy.gamedataserver.config.MongoKeys;
import org.ssafy.gamedataserver.dto.ingame.DamageDto;
import org.ssafy.gamedataserver.dto.ingame.InGameDto;
import org.ssafy.gamedataserver.dto.ingame.MonthlyHourDto;
import org.ssafy.gamedataserver.dto.ingame.MonthlyModeDto;
import org.ssafy.gamedataserver.dto.ingame.MonthlyWeaponDto;

import com.mongodb.BasicDBObject;

@Service
public class InGameService {
	
	private static final String GAME_HIT_PREFIX = "game:prod:kill:";
	private static final String COLL_NAME = MongoKeys.DAMAGE_EVENTS;
	
	private final MongoTemplate mongo;
	
	public InGameService(MongoTemplate mongoTemplate) {
		this.mongo = mongoTemplate;
	}
	
	/**
	 *RedisTemplate
	 *RedisTemplate<Key:String, Value:String> 
	 **/
	@Autowired
	private StringRedisTemplate redis;	
	
	/**
	 * Redis에 게임 중 Kill 정보 보내기
	 * **/
	public boolean saveRedis(DamageDto req) {
		
		// Redis에서 userSession(attackerId/HitId)에 대한 key 값이 존재할 때만,
		// Redis에 해당 로그를 전송한다.
		boolean hasKey = redis.hasKey("user:" + req.getAttackerId() + ":sessions") || redis.hasKey("user:" + req.getHitId() + ":sessions");
		
		if(!hasKey) {
			System.out.println("Redis doesn't have sessions for users: " + req.getAttackerId() +"/" + req.getHitId());
			return false;
		} 
		
		//Key 값
		String key = String.format(GAME_HIT_PREFIX + "%s:%s",
				req.getMatchId(), req.getAttackerId());
		
		// timestamp 존재 여부 확인
		long timeStamp = req.getTimeStamp()!= null && req.getTimeStamp()>0 ? req.getTimeStamp() : System.currentTimeMillis() ;
		
		// value 저장 값
		String value = String.format("{\"matchId\":\"%s\",\"attackerId\":\"%s\", \"hitId\":\"%s\" ,\"damage\":%d, \"weapon\":\"%s\", \"ts\":%d}",        
				req.getMatchId(), req.getAttackerId(), req.getHitId(), req.getDamage(), req.getWeapon(), timeStamp
				);
		
		// Redis List로 같은 Key 값이어도 겹치지 않게 한다.
		// 요청에 TTL값이 0 존재한다면 주어진 값을, 
		// 그렇지 않다면 30초동안 Redis에 Key-Value를 보관한다.
		redis.opsForList().leftPush(key, value);
		
		long ttl = (req.getTtlSeconds()!= null && req.getTtlSeconds() > 0) ? req.getTtlSeconds() :30L;
		redis.expire(key, Duration.ofSeconds(ttl));
		
		return true;
		
	}
	
	/**
	 * Log에 저장된 게임 데이터에 대한 분석된 정보 가져오기
	 * 월별 가장 많은 킬 수를 기록한 무기
	 * 사용자가 가장 많이 이용하는 시간대
	 * 가장 많이 이용하는 모드
	 * 왜 Wrapper Class로 묶었을까? 그냥 DTO로 묶었으면 안됐나
	 * 단순하면 Wrapper Class?
	 * 아니 애초에 DTO로 묶은거잖아 ㅋㅋ
	 * Wrapper class는 다른 뜻이고 말이야
	 * @param
	 * @return
	 **/
	public InGameDto getGameInfo() {
		
		return null;
	}
	
	// 월별 / 가장 많은 킬 수를 기록한 무기
	// Wand, Knife, Bow, SuddenDeath, SkyDive
	public List<MonthlyWeaponDto> getMostKillInfo() {	
		 Aggregation agg = Aggregation.newAggregation(
			        Aggregation.match(Criteria.where("ts").type(9)),

			        Aggregation.project("weapon", "ts")
			            .and(
			                DateOperators.DateToString.dateOf("ts")
			                    .toString("%Y-%m")
			                    .withTimezone(DateOperators.Timezone.valueOf("Asia/Seoul"))
			            ).as("ym"),

			        Aggregation.group("ym", "weapon").count().as("totalCount"),

			        // 미리 정렬해두고,
			        Aggregation.sort(Sort.by(Sort.Direction.ASC, "_id.ym")
			                             .and(Sort.by(Sort.Direction.DESC, "totalCount"))
			                             .and(Sort.by(Sort.Direction.ASC, "_id.weapon"))),

			        // 월별로 rank 배열 구성 (정렬된 상태로 push)
			        Aggregation.group("_id.ym")
			            .first("_id.ym").as("month")
			            .push(
			                new BasicDBObject("weapon", "$_id.weapon")
			                    .append("totalCount", "$totalCount")
			            ).as("ranking"),

			        Aggregation.sort(Sort.by(Sort.Direction.ASC, "month"))
			    );

			    return mongo.aggregate(agg, "damage_events", MonthlyWeaponDto.class)
			                        .getMappedResults();
		}
	
	
	// 월별 / 한 시간 단위로 getMostTimeInfo
	public List<MonthlyHourDto> getMostTimeInfo() {
		 Aggregation agg = Aggregation.newAggregation(
				// ts열이 Date 타입일 때만 집계한다.    
				 Aggregation.match(Criteria.where("ts").type(9)),

			        Aggregation.project("ts")
			            .and(
			                DateOperators.DateToString.dateOf("ts")
			                    .toString("%Y-%m")
			                    .withTimezone(DateOperators.Timezone.valueOf("Asia/Seoul"))
			            ).as("month")
			            .and(
			                DateOperators.Hour.hourOf("ts")
			                    .withTimezone(DateOperators.Timezone.valueOf("Asia/Seoul"))
			            ).as("hour"),

			        Aggregation.group("month", "hour").count().as("count"),

			        Aggregation.sort(Sort.by(Sort.Direction.ASC, "_id.month")
			                             .and(Sort.by(Sort.Direction.ASC, "_id.hour"))),

			        // 월별로 배열로 묶기: {hour, count, des}
			        Aggregation.group("_id.month")
			            .first("_id.month").as("month")
			            .push(
			                new BasicDBObject("hour", "$_id.hour")
			                    .append("count", "$count")
			                    .append("des",
			                        new Document("$concat", java.util.List.of(
			                            new Document("$toString", "$_id.hour"),
			                            " ~ ",
			                            new Document("$toString",
			                                new Document("$mod",
			                                    java.util.List.of(
			                                        new Document("$add", java.util.List.of("$_id.hour", 1)), 24
			                                    )
			                                )
			                            ),
			                            "시"
			                        ))
			                    )
			            ).as("hourInfo"),

			        Aggregation.sort(Sort.by(Sort.Direction.ASC, "month"))
			    );

			    return mongo.aggregate(agg, COLL_NAME, MonthlyHourDto.class)
			                        .getMappedResults();
	}
	
	
	// 월별 / single, team, private 가장 많이 한 모드
	public List<MonthlyModeDto> getMostModeInfo() {
		Aggregation agg = Aggregation.newAggregation(
		        Aggregation.match(Criteria.where("ts").type(9)),

		        Aggregation.project("matchId", "ts")
		            .and(
		                ArrayOperators.ArrayElemAt
		                    .arrayOf(StringOperators.Split.valueOf("matchId").split("_"))
		                    .elementAt(0)
		            ).as("mode")
		            .and(
		                DateOperators.DateToString.dateOf("ts")
		                    .toString("%Y-%m")
		                    .withTimezone(DateOperators.Timezone.valueOf("Asia/Seoul"))
		            ).as("month"),

		        ctx -> new org.bson.Document("$match",
		            new org.bson.Document("mode",
		                new org.bson.Document("$in",
		                    java.util.Arrays.asList("single","team","private")))),

		        Aggregation.group("month","mode").count().as("count"),

		        // 월 내 정렬을 위해 먼저 정렬
		        Aggregation.sort(
		            Sort.by(Sort.Direction.ASC, "_id.month")
		                .and(Sort.by(Sort.Direction.DESC, "count"))
		                .and(Sort.by(Sort.Direction.ASC, "_id.mode"))
		        ),

		        // 월별로 ranking 배열 구성
		        Aggregation.group("_id.month")
		            .first("_id.month").as("month")
		            .push(new BasicDBObject("mode", "$_id.mode")
		                     .append("count", "$count"))
		            .as("ranking"),

		        Aggregation.sort(Sort.by(Sort.Direction.ASC, "month"))
		    );

		    return mongo.aggregate(agg, COLL_NAME, MonthlyModeDto.class)
		                        .getMappedResults();
	}
	
}
