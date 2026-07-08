package org.ssafy.gamedataserver.security;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.ssafy.gamedataserver.entity.user.User;
import org.ssafy.gamedataserver.repository.UserRepository;

import java.time.Duration;

/**
 * Cache-Aside Pattern (Lazy Loading)을 사용한 세션 버전 관리
 * - Redis: 캐시 (빠른 조회)
 * - MySQL: 원본 저장소 (영구 보관)
 *
 * 여러 디바이스에서 동시 접속을 막기 위한 서비스
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionVersionService {
    private final UserRepository userRepository;
    private final StringRedisTemplate redis;

    private static final String VERSION_PREFIX = "user:version:";
    private static final Duration CACHE_TTL = Duration.ofHours(24); // 캐시 유지 시간

    /**
     * 사용자의 세션 버전 조회 (Cache-Aside Pattern)
     * 1. Redis 캐시 확인
     * 2. 캐시 미스 시 DB 조회
     * 3. DB 데이터를 Redis에 캐싱
     */
    public long getUserVersion(String username) {
        String cacheKey = VERSION_PREFIX + username;

        // 1. Redis 캐시 확인 (Cache Hit)
        String cachedVersion = redis.opsForValue().get(cacheKey);
        if (cachedVersion != null) {
            log.debug("Cache hit for user: {}, version: {}", username, cachedVersion);
            return Long.parseLong(cachedVersion);
        }

        // 2. DB에서 조회 (Cache Miss)
        log.debug("Cache miss for user: {}, loading from DB", username);
        Long dbVersion = userRepository.findByUsername(username)
            .map(User::getSessionVersion)
            .orElse(0L);

        // 3. Redis에 캐싱 (Write-Through)
        redis.opsForValue().set(cacheKey, String.valueOf(dbVersion), CACHE_TTL);

        return dbVersion;
    }

    /**
     * 사용자의 세션 버전 증가 (로그인 시 호출)
     * 1. DB 업데이트
     * 2. Redis 캐시 업데이트
     */
    @Transactional
    public long setUserVersion(String username) {
        // 1. DB에서 사용자 조회 및 버전 증가
        User user = userRepository.findByUsername(username)
            .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));

        Long newVersion = user.getSessionVersion() + 1;
        user.setSessionVersion(newVersion);
        userRepository.save(user);

        log.info("User {} session version updated: {} -> {}", username, newVersion - 1, newVersion);

        // 2. Redis 캐시 업데이트 (Write-Through)
        String cacheKey = VERSION_PREFIX + username;
        redis.opsForValue().set(cacheKey, String.valueOf(newVersion), CACHE_TTL);

        return newVersion;
    }

    /**
     * 사용자의 세션 버전 초기화 (로그아웃, 탈퇴 시 호출)
     * Redis 캐시 삭제
     */
    public void invalidateUserVersion(String username) {
        String cacheKey = VERSION_PREFIX + username;
        redis.delete(cacheKey);
        log.info("Session version cache invalidated for user: {}", username);
    }
}
