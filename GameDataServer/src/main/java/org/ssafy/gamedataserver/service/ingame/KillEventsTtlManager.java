package org.ssafy.gamedataserver.service.ingame;

import java.util.concurrent.TimeUnit;

import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;

import jakarta.annotation.PostConstruct;
import org.ssafy.gamedataserver.config.MongoKeys;

@Service
public class KillEventsTtlManager {

	private final MongoTemplate mongo;
	/***
	 * @Value
	 * **/
	// Value로 관리
	private int ttlDays = 45;

	// Collection 이름, TTL 기준, TTL 인덱스에 대한 정보를 초기화해준다.
	private static final String COLL = MongoKeys.DAMAGE_EVENTS;
	private static final String TTL_DATE_TIME = "ts";
	private static final String TTL_INDEX = "ts_ttl_idx";
	
	public KillEventsTtlManager( MongoTemplate mongo ) {
		this.mongo = mongo;
	}
	
	@PostConstruct
	public void collectionTtlconfig() {
		/**
		 * 확인되면 일 단위로 바꾸기
		 * **/
		// 일단 분 단위로 확인
		long ttlSeconds = ttlDays * 24L* 3600L;
		// long ttlSeconds = ttlDays * 60L;
				
		MongoDatabase db = mongo.getDb();
		MongoCollection<Document> collection = db.getCollection(COLL);
		
		// TTL 인덱스 이름이 존재하는지 확인한다.
		boolean exists = false;
		for(Document idx: collection.listIndexes()) {
			if(TTL_INDEX.equals(idx.getString("name"))){
				exists = true;
				System.out.println(TTL_INDEX);
				break;
			}
		}
		
		// 기본적으로 Document는 JSON 타입임을 명심한다.
		// TTL 기준이 없다면 만들어주고, 
		// TTL 인덱스에 대한 정보를 설정해준다.
		if(!exists) {
			collection.createIndex(
						new Document(TTL_DATE_TIME, 1),
						new IndexOptions()
						.name(TTL_INDEX)
						.expireAfter(ttlSeconds, TimeUnit.SECONDS)
					);
		}else {
			// 이미 TTL 기준 필드가 존재한다면,
			// TTL 인덱스에 대한 정보만 설정해준다.
			db.runCommand(
					new Document("collMod", COLL)
					.append(
							"index", new Document("name", TTL_INDEX)
									.append("expireAfterSeconds", ttlSeconds))
					);
		}
		
	}
	
	// 관리가자 TTL을 바꿀 수 있게 해준다.
	public void modifyTTl() {
		
		
	}
	
	
}
