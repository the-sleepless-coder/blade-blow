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
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ConcurrentHashMap vs Redis Cache-Aside 패턴 성능 비교 테스트
 *
 * 비교 항목:
 * 1. 조회 성능 (읽기 집약적)
 * 2. 쓰기 성능
 * 3. 동시성 처리
 * 4. 메모리 사용
 * 5. 서버 재시작 시 데이터 유지
 */
@Slf4j
@SpringBootTest
@ActiveProfiles("test")
public class SessionVersionPerformanceTest {

    @Autowired
    private SessionVersionService redisSessionService;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private UserRepository userRepository;

    // ConcurrentHashMap 기반 세션 관리 (기존 방식)
    private ConcurrentHashMapSessionService hashMapSessionService;

    private static final int TEST_USER_COUNT = 1000;
    private static final int CONCURRENT_THREADS = 100;
    private static final int OPERATIONS_PER_THREAD = 100;

    @BeforeEach
    void setUp() {
        // Redis 초기화
        redis.getConnectionFactory().getConnection().flushDb();

        // ConcurrentHashMap 서비스 초기화
        hashMapSessionService = new ConcurrentHashMapSessionService(userRepository);

        // 테스트 유저 생성
        createTestUsers();
    }

    @AfterEach
    void tearDown() {
        // 테스트 유저 삭제
        userRepository.deleteAll();
        redis.getConnectionFactory().getConnection().flushDb();
    }

    private void createTestUsers() {
        for (int i = 0; i < TEST_USER_COUNT; i++) {
            User user = User.builder()
                    .username("testuser" + i)
                    .password("password")
                    .nickname("User" + i)
                    .roles(Collections.singleton(Role.USER))
                    .sessionVersion(0L)
                    .build();
            userRepository.save(user);
        }
    }

    @Test
    @DisplayName("1. 단일 조회 성능 비교 - Redis vs ConcurrentHashMap")
    void compareReadPerformance() {
        String username = "testuser0";

        // 1차 조회로 캐시 워밍업
        redisSessionService.getUserVersion(username);
        hashMapSessionService.getUserVersion(username);

        // ConcurrentHashMap 조회 성능
        long hashMapStart = System.nanoTime();
        for (int i = 0; i < 10000; i++) {
            hashMapSessionService.getUserVersion(username);
        }
        long hashMapDuration = System.nanoTime() - hashMapStart;

        // Redis 조회 성능 (캐시 히트)
        long redisStart = System.nanoTime();
        for (int i = 0; i < 10000; i++) {
            redisSessionService.getUserVersion(username);
        }
        long redisDuration = System.nanoTime() - redisStart;

        log.info("=== 단일 조회 성능 비교 (10,000회) ===");
        log.info("ConcurrentHashMap: {} ms", hashMapDuration / 1_000_000.0);
        log.info("Redis Cache-Aside: {} ms", redisDuration / 1_000_000.0);
        log.info("성능 차이: {}x", (double) redisDuration / hashMapDuration);
    }

    @Test
    @DisplayName("2. 쓰기 성능 비교 - Redis vs ConcurrentHashMap")
    void compareWritePerformance() {
        // ConcurrentHashMap 쓰기 성능
        long hashMapStart = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            String username = "testuser" + (i % TEST_USER_COUNT);
            hashMapSessionService.setUserVersion(username);
        }
        long hashMapDuration = System.nanoTime() - hashMapStart;

        // Redis 쓰기 성능
        long redisStart = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            String username = "testuser" + (i % TEST_USER_COUNT);
            redisSessionService.setUserVersion(username);
        }
        long redisDuration = System.nanoTime() - redisStart;

        log.info("=== 쓰기 성능 비교 (1,000회) ===");
        log.info("ConcurrentHashMap: {} ms", hashMapDuration / 1_000_000.0);
        log.info("Redis Cache-Aside: {} ms", redisDuration / 1_000_000.0);
        log.info("성능 차이: {}x", (double) redisDuration / hashMapDuration);
    }

    @Test
    @DisplayName("3. 동시성 테스트 - 다중 스레드 읽기/쓰기")
    void concurrentAccessTest() throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREADS);

        // ConcurrentHashMap 동시성 테스트
        CountDownLatch hashMapLatch = new CountDownLatch(CONCURRENT_THREADS);
        AtomicLong hashMapErrors = new AtomicLong(0);

        long hashMapStart = System.currentTimeMillis();
        for (int i = 0; i < CONCURRENT_THREADS; i++) {
            final int threadId = i;
            executor.submit(() -> {
                try {
                    for (int j = 0; j < OPERATIONS_PER_THREAD; j++) {
                        String username = "testuser" + (threadId % TEST_USER_COUNT);
                        if (j % 10 == 0) {
                            hashMapSessionService.setUserVersion(username);
                        } else {
                            hashMapSessionService.getUserVersion(username);
                        }
                    }
                } catch (Exception e) {
                    hashMapErrors.incrementAndGet();
                    log.error("HashMap error", e);
                } finally {
                    hashMapLatch.countDown();
                }
            });
        }
        hashMapLatch.await();
        long hashMapDuration = System.currentTimeMillis() - hashMapStart;

        // Redis 동시성 테스트
        CountDownLatch redisLatch = new CountDownLatch(CONCURRENT_THREADS);
        AtomicLong redisErrors = new AtomicLong(0);

        long redisStart = System.currentTimeMillis();
        for (int i = 0; i < CONCURRENT_THREADS; i++) {
            final int threadId = i;
            executor.submit(() -> {
                try {
                    for (int j = 0; j < OPERATIONS_PER_THREAD; j++) {
                        String username = "testuser" + (threadId % TEST_USER_COUNT);
                        if (j % 10 == 0) {
                            redisSessionService.setUserVersion(username);
                        } else {
                            redisSessionService.getUserVersion(username);
                        }
                    }
                } catch (Exception e) {
                    redisErrors.incrementAndGet();
                    log.error("Redis error", e);
                } finally {
                    redisLatch.countDown();
                }
            });
        }
        redisLatch.await();
        long redisDuration = System.currentTimeMillis() - redisStart;

        executor.shutdown();

        log.info("=== 동시성 테스트 ({} 스레드 x {} 작업) ===", CONCURRENT_THREADS, OPERATIONS_PER_THREAD);
        log.info("ConcurrentHashMap: {} ms, 오류: {}", hashMapDuration, hashMapErrors.get());
        log.info("Redis Cache-Aside: {} ms, 오류: {}", redisDuration, redisErrors.get());

        assertEquals(0, hashMapErrors.get(), "HashMap should have no errors");
        assertEquals(0, redisErrors.get(), "Redis should have no errors");
    }

    @Test
    @DisplayName("4. 캐시 미스 시나리오 - DB 조회 비교")
    void cacheMissScenario() {
        String username = "testuser500";

        // ConcurrentHashMap: 첫 조회 시 DB 접근
        long hashMapStart = System.nanoTime();
        long hashMapVersion = hashMapSessionService.getUserVersion(username);
        long hashMapDuration = System.nanoTime() - hashMapStart;

        // Redis: 캐시 미스 시 DB 접근 후 캐싱
        redis.delete("user:version:" + username); // 캐시 삭제
        long redisStart = System.nanoTime();
        long redisVersion = redisSessionService.getUserVersion(username);
        long redisDuration = System.nanoTime() - redisStart;

        log.info("=== 캐시 미스 시나리오 (첫 조회) ===");
        log.info("ConcurrentHashMap: {} μs", hashMapDuration / 1000.0);
        log.info("Redis Cache-Aside: {} μs", redisDuration / 1000.0);

        assertEquals(hashMapVersion, redisVersion, "Versions should match");

        // 후속 조회 성능 비교 (캐시 히트)
        long hashMapHitStart = System.nanoTime();
        hashMapSessionService.getUserVersion(username);
        long hashMapHitDuration = System.nanoTime() - hashMapHitStart;

        long redisHitStart = System.nanoTime();
        redisSessionService.getUserVersion(username);
        long redisHitDuration = System.nanoTime() - redisHitStart;

        log.info("=== 캐시 히트 시나리오 (두 번째 조회) ===");
        log.info("ConcurrentHashMap: {} μs", hashMapHitDuration / 1000.0);
        log.info("Redis Cache-Aside: {} μs", redisHitDuration / 1000.0);
    }

    @Test
    @DisplayName("5. 메모리 사용량 시뮬레이션")
    void memoryUsageSimulation() {
        log.info("=== 메모리 사용량 비교 ===");

        // ConcurrentHashMap: 모든 사용자 데이터 로드
        long hashMapMemoryBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        for (int i = 0; i < TEST_USER_COUNT; i++) {
            hashMapSessionService.getUserVersion("testuser" + i);
        }
        long hashMapMemoryAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long hashMapMemory = hashMapMemoryAfter - hashMapMemoryBefore;

        log.info("ConcurrentHashMap 메모리 사용: {} KB ({}명 사용자)",
                hashMapMemory / 1024, TEST_USER_COUNT);
        log.info("ConcurrentHashMap 크기: {}", hashMapSessionService.getSize());

        // Redis: TTL 기반 자동 메모리 관리
        for (int i = 0; i < TEST_USER_COUNT; i++) {
            redisSessionService.getUserVersion("testuser" + i);
        }

        Long redisKeys = redis.getConnectionFactory().getConnection().dbSize();
        log.info("Redis 키 개수: {}", redisKeys);
        log.info("Redis 특징: TTL(24시간) 기반 자동 메모리 관리, 영구 저장 없음");
        log.info("ConcurrentHashMap 특징: 서버 재시작 시 데이터 유실, 수동 메모리 관리 필요");
    }

    @Test
    @DisplayName("6. 서버 재시작 시나리오 - 데이터 영속성")
    void serverRestartScenario() {
        String username = "testuser100";

        // 두 서비스 모두 버전 증가
        long hashMapVersion = hashMapSessionService.setUserVersion(username);
        long redisVersion = redisSessionService.setUserVersion(username);

        log.info("=== 서버 재시작 시뮬레이션 ===");
        log.info("초기 버전 - HashMap: {}, Redis: {}", hashMapVersion, redisVersion);

        // ConcurrentHashMap: 메모리 초기화 (서버 재시작 시뮬레이션)
        hashMapSessionService.clearAll();
        long hashMapAfterRestart = hashMapSessionService.getUserVersion(username);

        // Redis: DB에서 복구 + 캐싱
        redis.delete("user:version:" + username); // 캐시 삭제
        long redisAfterRestart = redisSessionService.getUserVersion(username);

        log.info("재시작 후 - HashMap: {}, Redis: {}", hashMapAfterRestart, redisAfterRestart);

        assertTrue(hashMapAfterRestart < redisAfterRestart,
                "HashMap은 DB에서 재로드, Redis도 DB에서 재로드하지만 이전 증가된 값 유지");
    }

    @Test
    @DisplayName("7. 읽기 집약적 워크로드 (90% 읽기, 10% 쓰기)")
    void readIntensiveWorkload() throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(50);
        int totalOps = 10000;

        // ConcurrentHashMap
        CountDownLatch hashMapLatch = new CountDownLatch(totalOps);
        long hashMapStart = System.currentTimeMillis();
        for (int i = 0; i < totalOps; i++) {
            final int opId = i;
            executor.submit(() -> {
                try {
                    String username = "testuser" + (opId % 100);
                    if (opId % 10 == 0) {
                        hashMapSessionService.setUserVersion(username);
                    } else {
                        hashMapSessionService.getUserVersion(username);
                    }
                } finally {
                    hashMapLatch.countDown();
                }
            });
        }
        hashMapLatch.await();
        long hashMapDuration = System.currentTimeMillis() - hashMapStart;

        // Redis
        CountDownLatch redisLatch = new CountDownLatch(totalOps);
        long redisStart = System.currentTimeMillis();
        for (int i = 0; i < totalOps; i++) {
            final int opId = i;
            executor.submit(() -> {
                try {
                    String username = "testuser" + (opId % 100);
                    if (opId % 10 == 0) {
                        redisSessionService.setUserVersion(username);
                    } else {
                        redisSessionService.getUserVersion(username);
                    }
                } finally {
                    redisLatch.countDown();
                }
            });
        }
        redisLatch.await();
        long redisDuration = System.currentTimeMillis() - redisStart;

        executor.shutdown();

        log.info("=== 읽기 집약적 워크로드 (90% 읽기, 10% 쓰기, {} 작업) ===", totalOps);
        log.info("ConcurrentHashMap: {} ms", hashMapDuration);
        log.info("Redis Cache-Aside: {} ms", redisDuration);
        log.info("성능 차이: {}x", (double) redisDuration / hashMapDuration);
    }

    /**
     * ConcurrentHashMap 기반 세션 버전 관리 (기존 방식)
     * In-Memory만 사용, 서버 재시작 시 데이터 유실
     */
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
