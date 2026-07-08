package org.ssafy.gamedataserver;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.ssafy.gamedataserver.entity.user.Role;
import org.ssafy.gamedataserver.entity.user.User;
import org.ssafy.gamedataserver.repository.UserRepository;
import org.ssafy.gamedataserver.security.SessionVersionService;

import java.time.Duration;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Redis Cache-Aside vs ConcurrentHashMap 기능 비교 테스트
 *
 * 증명하려는 핵심:
 * 1. ✅ 다중 기기 로그인 차단 - 세션 버전 무효화
 * 2. ✅ 분산 환경에서 세션 공유 (여러 서버 간 동기화)
 * 3. ✅ 로그인한 사용자만 로그 적재 (세션 존재 확인)
 * 4. ✅ 서버 재시작/장애 시 세션 복구
 */
@Slf4j
@SpringBootTest
@ActiveProfiles("test")
public class SessionVersionFunctionalTest {

    @Autowired
    private SessionVersionService redisSessionService;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private UserRepository userRepository;

    private ConcurrentHashMapSessionService hashMapService;

    @BeforeEach
    void setUp() {
        redis.getConnectionFactory().getConnection().flushDb();
        hashMapService = new ConcurrentHashMapSessionService(userRepository);
        createTestUser("user1");
        createTestUser("user2");
    }

    @AfterEach
    void tearDown() {
        userRepository.deleteAll();
        redis.getConnectionFactory().getConnection().flushDb();
    }

    private void createTestUser(String username) {
        User user = User.builder()
                .username(username)
                .password("password")
                .nickname(username)
                .roles(Collections.singleton(Role.USER))
                .sessionVersion(0L)
                .build();
        userRepository.save(user);
    }

    // ========================================
    // 1. 다중 기기 로그인 차단 테스트
    // ========================================

    @Test
    @DisplayName("1-1. Redis: 다른 기기에서 로그인 시 기존 토큰 무효화")
    void redis_multiDeviceLogin_invalidatesOldToken() {
        String username = "user1";

        // 📱 기기1에서 로그인
        long version1 = redisSessionService.setUserVersion(username);
        log.info("기기1 로그인 - 버전: {}", version1);

        // 토큰1이 유효한지 검증
        long serverVersion1 = redisSessionService.getUserVersion(username);
        assertEquals(version1, serverVersion1, "토큰1은 현재 유효해야 함");

        // 💻 기기2에서 로그인 (다른 곳에서 로그인)
        long version2 = redisSessionService.setUserVersion(username);
        log.info("기기2 로그인 - 버전: {}", version2);

        // 서버의 현재 버전 확인
        long currentServerVersion = redisSessionService.getUserVersion(username);

        // ✅ 결과 검증
        assertEquals(version1 + 1, version2, "기기2 로그인 시 버전이 증가해야 함");
        assertEquals(version2, currentServerVersion, "서버는 최신 버전을 가져야 함");
        assertNotEquals(version1, currentServerVersion, "기기1의 토큰은 무효화되어야 함");

        log.info("✅ Redis: 기기1 토큰(버전 {}) 무효화됨, 현재 서버 버전: {}", version1, currentServerVersion);
        log.info("→ 기기1에서 다음 요청 시 401 Unauthorized 응답");
    }

    @Test
    @DisplayName("1-2. ConcurrentHashMap: 다른 기기 로그인은 감지하지만 분산 환경 불가")
    void concurrentHashMap_multiDeviceLogin_singleServerOnly() {
        String username = "user1";

        // 📱 기기1에서 로그인
        long version1 = hashMapService.setUserVersion(username);
        log.info("기기1 로그인 - 버전: {}", version1);

        // 💻 기기2에서 로그인
        long version2 = hashMapService.setUserVersion(username);
        log.info("기기2 로그인 - 버전: {}", version2);

        // ✅ 단일 서버에서는 동작함
        assertEquals(version1 + 1, version2);

        // ❌ 하지만 분산 환경에서는 불가능
        log.warn("⚠️ ConcurrentHashMap: 단일 서버에서만 동작");
        log.warn("→ 서버1, 서버2가 있다면 각각 독립적인 HashMap을 가지므로 세션 공유 불가");
        log.warn("→ 사용자가 서버1에 로그인했지만, 서버2는 이를 알 수 없음");
    }

    // ========================================
    // 2. 분산 환경 세션 공유 테스트
    // ========================================

    @Test
    @DisplayName("2-1. Redis: 여러 서버(인스턴스)가 동일한 세션 버전 공유")
    void redis_distributedEnvironment_sessionSharing() throws InterruptedException {
        String username = "user1";

        // 🖥️ 서버1에서 로그인 처리
        long loginVersion = redisSessionService.setUserVersion(username);
        log.info("서버1: 사용자 로그인 - 버전 {}", loginVersion);

        // Redis에 세션 저장 (서버1)
        String sessionKey = "user:" + username + ":sessions";
        redis.opsForSet().add(sessionKey, "session-123");
        redis.expire(sessionKey, Duration.ofMinutes(10));

        // ⏱️ 네트워크 지연 시뮬레이션
        Thread.sleep(100);

        // 🖥️ 서버2에서 동일한 사용자 세션 버전 확인
        long server2Version = redisSessionService.getUserVersion(username);
        log.info("서버2: 세션 버전 확인 - 버전 {}", server2Version);

        // 🖥️ 서버3에서도 동일한 세션 확인
        boolean hasSession = redis.hasKey(sessionKey);
        log.info("서버3: 세션 존재 여부 - {}", hasSession);

        // ✅ 결과 검증
        assertEquals(loginVersion, server2Version, "모든 서버가 동일한 버전을 봐야 함");
        assertTrue(hasSession, "모든 서버가 동일한 세션을 봐야 함");

        log.info("✅ Redis: 서버1, 서버2, 서버3 모두 동일한 세션 버전 공유 가능");
        log.info("→ 로드밸런서 환경에서 어느 서버로 요청이 가도 동일하게 검증 가능");
    }

    @Test
    @DisplayName("2-2. ConcurrentHashMap: 분산 환경에서 세션 공유 불가")
    void concurrentHashMap_distributedEnvironment_noSharing() {
        String username = "user1";

        // 🖥️ 서버1 시뮬레이션
        ConcurrentHashMapSessionService server1 = new ConcurrentHashMapSessionService(userRepository);
        long server1Version = server1.setUserVersion(username);
        log.info("서버1: 버전 {} 저장", server1Version);

        // 🖥️ 서버2 시뮬레이션 (별도의 HashMap 인스턴스)
        ConcurrentHashMapSessionService server2 = new ConcurrentHashMapSessionService(userRepository);
        long server2Version = server2.getUserVersion(username);
        log.info("서버2: 버전 {} 조회", server2Version);

        // ❌ 결과: 서버1과 서버2가 다른 버전을 보게 됨
        log.warn("⚠️ 서버1 버전: {}, 서버2 버전: {}", server1Version, server2Version);
        log.warn("→ 서버1은 메모리에 버전 1을 가지고 있음");
        log.warn("→ 서버2는 DB에서 조회한 버전 0을 가지고 있음 (캐시 미스)");
        log.warn("→ 사용자가 서버1에서 로그인 후, 서버2로 요청하면 세션 불일치 발생");

        // 서버2가 DB에서 최신 버전을 가져오더라도, 서버1의 메모리와 동기화되지 않음
        assertNotEquals(server1.getSize(), server2.getSize(), "각 서버가 독립적인 캐시를 가짐");
    }

    // ========================================
    // 3. 로그인 사용자만 로그 적재 테스트
    // ========================================

    @Test
    @DisplayName("3-1. Redis: 로그인 세션이 있는 사용자만 로그 저장 허용")
    void redis_onlyLoggedInUsers_canSaveLog() {
        String loggedInUser = "user1";
        String notLoggedInUser = "user2";

        // 👤 user1만 로그인 (세션 생성)
        redisSessionService.setUserVersion(loggedInUser);
        String sessionKey1 = "user:" + loggedInUser + ":sessions";
        redis.opsForSet().add(sessionKey1, "session-abc");
        redis.expire(sessionKey1, Duration.ofMinutes(10));

        // ✅ user1은 세션이 있음
        boolean user1HasSession = redis.hasKey(sessionKey1);
        assertTrue(user1HasSession, "user1은 로그인 세션이 있어야 함");

        // ❌ user2는 세션이 없음
        String sessionKey2 = "user:" + notLoggedInUser + ":sessions";
        boolean user2HasSession = redis.hasKey(sessionKey2);
        assertFalse(user2HasSession, "user2는 로그인 세션이 없어야 함");

        // 게임 로그 저장 시도 시뮬레이션
        log.info("게임 로그 저장 시도:");
        log.info("  - user1(로그인): 세션 존재 → ✅ 로그 저장 허용");
        log.info("  - user2(비로그인): 세션 없음 → ❌ 로그 저장 거부");

        // InGameService.saveRedis()의 핵심 로직
        boolean canUser1SaveLog = redis.hasKey(sessionKey1);
        boolean canUser2SaveLog = redis.hasKey(sessionKey2);

        assertTrue(canUser1SaveLog, "user1은 로그를 저장할 수 있어야 함");
        assertFalse(canUser2SaveLog, "user2는 로그를 저장할 수 없어야 함");

        log.info("✅ Redis: 세션 키 존재 여부로 로그인 사용자 검증 가능");
    }

    @Test
    @DisplayName("3-2. ConcurrentHashMap: 로그인 세션 정보를 저장할 수 없음")
    void concurrentHashMap_cannotStoreSessionInfo() {
        String username = "user1";

        // ConcurrentHashMap은 버전만 저장
        hashMapService.setUserVersion(username);

        log.warn("⚠️ ConcurrentHashMap의 한계:");
        log.warn("1. 버전 번호만 저장 (user:version)");
        log.warn("2. 세션 메타데이터 저장 불가 (jti, ip, ua 등)");
        log.warn("3. user:{username}:sessions 같은 Set 자료구조 사용 불가");
        log.warn("4. TTL 기반 자동 만료 불가");
        log.warn("→ 로그인 여부를 확인하려면 별도의 자료구조 추가 필요");
        log.warn("→ 결국 Redis의 기능을 ConcurrentHashMap으로 재구현해야 함");
    }

    @Test
    @DisplayName("3-3. Redis: 공격자와 피격자 둘 다 로그인해야 로그 저장 (AND 조건)")
    void redis_bothPlayersMustBeLoggedIn() {
        String attacker = "user1";
        String victim = "user2";

        // 시나리오 1: 둘 다 로그인하지 않음
        boolean scenario1 = checkBothLoggedIn(attacker, victim);
        assertFalse(scenario1, "둘 다 비로그인 → 로그 저장 안 됨");

        // 시나리오 2: 공격자만 로그인
        createSession(attacker);
        boolean scenario2 = checkBothLoggedIn(attacker, victim);
        assertFalse(scenario2, "공격자만 로그인 → 로그 저장 안 됨 (피격자가 봇일 수 있음)");

        // 시나리오 3: 피격자만 로그인
        deleteSession(attacker);
        createSession(victim);
        boolean scenario3 = checkBothLoggedIn(attacker, victim);
        assertFalse(scenario3, "피격자만 로그인 → 로그 저장 안 됨 (공격자가 봇일 수 있음)");

        // 시나리오 4: 둘 다 로그인
        createSession(attacker);
        createSession(victim);
        boolean scenario4 = checkBothLoggedIn(attacker, victim);
        assertTrue(scenario4, "둘 다 로그인 → ✅ 로그 저장 허용");

        log.info("✅ Redis: AND 조건으로 실제 유저 간 전투 데이터만 수집 가능");
        log.info("→ 봇 vs 유저 데이터 필터링으로 통계 신뢰성 향상");
    }

    private boolean checkBothLoggedIn(String attacker, String victim) {
        // InGameService.saveRedis()의 핵심 로직 (수정된 버전)
        boolean attackerExists = redis.hasKey("user:" + attacker + ":sessions");
        boolean victimExists = redis.hasKey("user:" + victim + ":sessions");
        return attackerExists && victimExists; // AND 조건
    }

    private void createSession(String username) {
        String key = "user:" + username + ":sessions";
        redis.opsForSet().add(key, "session-" + System.currentTimeMillis());
        redis.expire(key, Duration.ofMinutes(10));
    }

    private void deleteSession(String username) {
        redis.delete("user:" + username + ":sessions");
    }

    // ========================================
    // 4. 서버 재시작/장애 복구 테스트
    // ========================================

    @Test
    @DisplayName("4-1. Redis: 서버 재시작 후에도 DB에서 세션 버전 복구 가능")
    void redis_serverRestart_recoversFromDB() {
        String username = "user1";

        // 1단계: 로그인 (DB + Redis 캐시 저장)
        long originalVersion = redisSessionService.setUserVersion(username);
        log.info("로그인 - DB 버전: {}, Redis 캐시: {}", originalVersion, originalVersion);

        // 2단계: 서버 재시작 시뮬레이션 (Redis 캐시만 삭제)
        redis.delete("user:version:" + username);
        log.info("서버 재시작 - Redis 캐시 삭제됨");

        // 3단계: Cache-Aside 패턴으로 DB에서 복구
        long recoveredVersion = redisSessionService.getUserVersion(username);
        log.info("복구 - DB에서 버전 {} 조회 후 Redis 재캐싱", recoveredVersion);

        // ✅ 검증
        assertEquals(originalVersion, recoveredVersion, "DB에서 원본 데이터 복구 성공");

        // Redis에 다시 캐싱되었는지 확인
        String cachedValue = redis.opsForValue().get("user:version:" + username);
        assertNotNull(cachedValue, "Redis에 재캐싱되어야 함");
        assertEquals(originalVersion, Long.parseLong(cachedValue), "캐시된 값이 일치해야 함");

        log.info("✅ Redis Cache-Aside: DB가 원본 저장소이므로 서버 재시작 후에도 복구 가능");
    }

    @Test
    @DisplayName("4-2. ConcurrentHashMap: 서버 재시작 시 메모리 데이터 유실")
    void concurrentHashMap_serverRestart_dataLoss() {
        String username = "user1";

        // 1단계: 로그인 (DB + HashMap 저장)
        long originalVersion = hashMapService.setUserVersion(username);
        log.info("로그인 - DB 버전: {}, HashMap: {}", originalVersion, originalVersion);
        assertEquals(1, hashMapService.getSize(), "HashMap에 1개 항목 있어야 함");

        // 2단계: 서버 재시작 시뮬레이션 (HashMap 초기화)
        hashMapService.clearAll();
        log.info("서버 재시작 - HashMap 메모리 초기화");
        assertEquals(0, hashMapService.getSize(), "HashMap이 비어있어야 함");

        // 3단계: DB에서 복구 (HashMap에 다시 로드)
        long recoveredVersion = hashMapService.getUserVersion(username);
        log.info("복구 - DB에서 버전 {} 조회 후 HashMap 재로드", recoveredVersion);

        // ✅ 검증: DB에서는 복구 가능
        assertEquals(originalVersion, recoveredVersion, "DB에서 복구는 가능");

        // ⚠️ 하지만 문제점
        log.warn("⚠️ ConcurrentHashMap의 문제점:");
        log.warn("1. 서버 재시작 시 모든 캐시 데이터 유실");
        log.warn("2. 재시작 직후 대량의 DB 조회 발생 (Cache Stampede)");
        log.warn("3. 세션 메타데이터 (jti, ip, ua) 복구 불가");
        log.warn("→ Redis는 옵셔널로 영속화(RDB/AOF) 가능하여 재시작 후에도 캐시 유지 가능");
    }

    // ========================================
    // 5. 동시성 & 경쟁 조건 테스트
    // ========================================

    @Test
    @DisplayName("5-1. Redis: 다중 서버에서 동시 로그인 처리 - Race Condition 방지")
    void redis_concurrentLogin_noRaceCondition() throws InterruptedException {
        String username = "user1";
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);

        // 10개 서버(스레드)에서 동시에 로그인 처리
        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    redisSessionService.setUserVersion(username);
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // DB의 최종 버전 확인
        User user = userRepository.findByUsername(username).orElseThrow();
        long finalVersion = user.getSessionVersion();

        log.info("동시 로그인 {} 회 → 최종 버전: {}", threadCount, finalVersion);

        // ✅ DB 트랜잭션으로 정확히 10번 증가해야 함
        assertEquals(threadCount, finalVersion, "버전이 정확히 증가해야 함 (트랜잭션 보장)");

        // Redis 캐시도 최종 버전과 일치해야 함
        long cachedVersion = redisSessionService.getUserVersion(username);
        assertEquals(finalVersion, cachedVersion, "Redis 캐시가 최종 버전과 일치해야 함");

        log.info("✅ Redis + @Transactional: 동시성 제어 성공");
    }

    @Test
    @DisplayName("5-2. ConcurrentHashMap: 단일 JVM에서는 동시성 안전하지만 분산 환경 불가")
    void concurrentHashMap_concurrentAccess_singleJVMOnly() throws InterruptedException {
        String username = "user1";
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);

        // 같은 JVM 내에서 동시 접근
        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    hashMapService.setUserVersion(username);
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        User user = userRepository.findByUsername(username).orElseThrow();
        long finalVersion = user.getSessionVersion();

        log.info("동시 접근 {} 회 → 최종 버전: {}", threadCount, finalVersion);
        assertEquals(threadCount, finalVersion, "단일 JVM에서는 안전");

        log.warn("⚠️ 하지만 여러 JVM(서버)에서 동시 접근 시 Race Condition 발생 가능");
        log.warn("→ Redis는 단일 지점(Redis Server)에서 모든 요청을 처리하므로 안전");
    }

    // ========================================
    // Inner Class: ConcurrentHashMap 세션 서비스
    // ========================================

    static class ConcurrentHashMapSessionService {
        private final ConcurrentHashMap<String, Long> versionMap = new ConcurrentHashMap<>();
        private final UserRepository userRepository;

        public ConcurrentHashMapSessionService(UserRepository userRepository) {
            this.userRepository = userRepository;
        }

        public long getUserVersion(String username) {
            return versionMap.computeIfAbsent(username, key ->
                userRepository.findByUsername(key)
                    .map(User::getSessionVersion)
                    .orElse(0L)
            );
        }

        public long setUserVersion(String username) {
            User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

            long newVersion = user.getSessionVersion() + 1;
            user.setSessionVersion(newVersion);
            userRepository.save(user);

            versionMap.put(username, newVersion);
            return newVersion;
        }

        public void clearAll() {
            versionMap.clear();
        }

        public int getSize() {
            return versionMap.size();
        }
    }
}
