package org.ssafy.gamedataserver.security;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Cache-Aside Pattern (Lazy Loading)을 사용한 세션 버전 관리
 * - Redis: 캐시 (빠른 조회)
 * - MySQL: 원본 저장소 (영구 보관)
 *
 * 여러 디바이스에서 동시 접속을 막기 위한 서비스
 */
public class SessionVersionServiceBackup {
    private final ConcurrentHashMap<String, Long> userVersions = new ConcurrentHashMap<>();

    public long getUserVersion(String username) {
        return userVersions.getOrDefault(username, 0L);
    }

    public long setUserVersion(String username) {
        // 동시성 문제로 get 한 다음 set 하면 안되고 merge 사용해야한다.
        return userVersions.merge(username, 1L, Long::sum);
    }
}