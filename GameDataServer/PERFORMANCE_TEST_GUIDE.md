# ConcurrentHashMap vs Redis Cache-Aside 성능 비교 테스트

## 📋 개요

이 테스트는 세션 버전 관리에서 **ConcurrentHashMap (In-Memory)** 방식과 **Redis Cache-Aside 패턴**의 성능 차이를 비교합니다.

## 🎯 테스트 목적

1. **읽기 성능 비교**: 캐시 히트 시 조회 속도
2. **쓰기 성능 비교**: 버전 업데이트 속도
3. **동시성 처리**: 다중 스레드 환경에서의 안정성
4. **메모리 관리**: 메모리 사용 패턴
5. **데이터 영속성**: 서버 재시작 시 데이터 유지
6. **실전 워크로드**: 읽기 집약적 시나리오

## 🔧 사전 준비

### 1. Redis 서버 실행

```bash
# Docker를 사용하는 경우
docker run -d -p 6379:6379 --name redis-test redis:latest

# 또는 로컬 Redis 실행
redis-server
```

### 2. 의존성 설치

```bash
cd GameDataServer
./gradlew clean build
```

### 3. 테스트 실행

```bash
# 전체 테스트 실행
./gradlew test --tests SessionVersionPerformanceTest

# 특정 테스트만 실행
./gradlew test --tests SessionVersionPerformanceTest.compareReadPerformance
./gradlew test --tests SessionVersionPerformanceTest.compareWritePerformance
./gradlew test --tests SessionVersionPerformanceTest.concurrentAccessTest
```

## 📊 테스트 시나리오

### 1️⃣ 단일 조회 성능 비교 (10,000회)

**측정 항목:**
- ConcurrentHashMap: In-Memory 직접 조회
- Redis: Cache-Aside 패턴 (캐시 히트)

**예상 결과:**
```
=== 단일 조회 성능 비교 (10,000회) ===
ConcurrentHashMap: 5-10 ms
Redis Cache-Aside: 50-100 ms
성능 차이: 10-20x (ConcurrentHashMap이 더 빠름)
```

**분석:**
- ConcurrentHashMap은 로컬 메모리 접근으로 매우 빠름
- Redis는 네트워크 I/O가 포함되어 상대적으로 느림

---

### 2️⃣ 쓰기 성능 비교 (1,000회)

**측정 항목:**
- 버전 증가 + DB 저장 + 캐시 업데이트

**예상 결과:**
```
=== 쓰기 성능 비교 (1,000회) ===
ConcurrentHashMap: 500-800 ms
Redis Cache-Aside: 800-1500 ms
성능 차이: 1.5-2x (ConcurrentHashMap이 약간 빠름)
```

**분석:**
- 둘 다 DB 쓰기가 포함되므로 차이가 작음
- Redis는 추가로 캐시 업데이트 네트워크 비용 발생

---

### 3️⃣ 동시성 테스트 (100 스레드 x 100 작업)

**측정 항목:**
- 다중 스레드 환경에서 안정성
- 오류 발생 여부

**예상 결과:**
```
=== 동시성 테스트 (100 스레드 x 100 작업) ===
ConcurrentHashMap: 2000-3000 ms, 오류: 0
Redis Cache-Aside: 3000-5000 ms, 오류: 0
```

**분석:**
- 둘 다 안정적으로 동작
- Redis는 네트워크 오버헤드로 더 느림
- 트랜잭션 처리는 둘 다 DB 레벨에서 보장

---

### 4️⃣ 캐시 미스 시나리오

**측정 항목:**
- 첫 조회 시 DB 접근 시간
- 두 번째 조회 시 캐시 히트 시간

**예상 결과:**
```
=== 캐시 미스 시나리오 (첫 조회) ===
ConcurrentHashMap: 500-1000 μs
Redis Cache-Aside: 500-1000 μs

=== 캐시 히트 시나리오 (두 번째 조회) ===
ConcurrentHashMap: 1-5 μs
Redis Cache-Aside: 50-100 μs
```

**분석:**
- 캐시 미스 시: 둘 다 DB 접근으로 비슷
- 캐시 히트 시: ConcurrentHashMap이 압도적으로 빠름

---

### 5️⃣ 메모리 사용량 시뮬레이션

**측정 항목:**
- 1000명 사용자 데이터 로드 시 메모리 사용량

**예상 결과:**
```
=== 메모리 사용량 비교 ===
ConcurrentHashMap 메모리 사용: 50-100 KB (1000명 사용자)
ConcurrentHashMap 크기: 1000

Redis 키 개수: 1000+
Redis 특징: TTL(24시간) 기반 자동 메모리 관리
ConcurrentHashMap 특징: 서버 재시작 시 데이터 유실
```

**분석:**
- ConcurrentHashMap: 수동으로 메모리 관리 필요
- Redis: TTL로 자동 메모리 회수

---

### 6️⃣ 서버 재시작 시나리오

**측정 항목:**
- 서버 재시작 후 데이터 복구 능력

**예상 결과:**
```
=== 서버 재시작 시뮬레이션 ===
초기 버전 - HashMap: 1, Redis: 1
재시작 후 - HashMap: 1 (DB에서 재로드), Redis: 1 (DB에서 재로드)
```

**분석:**
- ConcurrentHashMap: 메모리 클리어 → DB에서 재로드
- Redis: 캐시 클리어 → DB에서 재로드
- 둘 다 DB가 원본 저장소이므로 데이터 복구 가능

---

### 7️⃣ 읽기 집약적 워크로드 (90% 읽기, 10% 쓰기)

**측정 항목:**
- 실전 환경 시뮬레이션 (10,000 작업)

**예상 결과:**
```
=== 읽기 집약적 워크로드 (90% 읽기, 10% 쓰기, 10000 작업) ===
ConcurrentHashMap: 1000-1500 ms
Redis Cache-Aside: 2000-3000 ms
성능 차이: 2-3x (ConcurrentHashMap이 더 빠름)
```

**분석:**
- 읽기가 많은 환경에서 ConcurrentHashMap 우위
- 하지만 Redis는 분산 환경, 데이터 영속성 등 추가 이점 제공

---

## 📈 종합 비교

| 항목 | ConcurrentHashMap | Redis Cache-Aside | 승자 |
|------|-------------------|-------------------|------|
| **읽기 성능** | ⭐⭐⭐⭐⭐ 매우 빠름 | ⭐⭐⭐ 빠름 | HashMap |
| **쓰기 성능** | ⭐⭐⭐⭐ 빠름 | ⭐⭐⭐ 보통 | HashMap |
| **메모리 관리** | ⭐⭐ 수동 관리 필요 | ⭐⭐⭐⭐⭐ TTL 자동 관리 | Redis |
| **데이터 영속성** | ⭐⭐ DB에 의존 | ⭐⭐⭐⭐ DB + Redis 옵션 | Redis |
| **분산 환경** | ❌ 불가능 | ⭐⭐⭐⭐⭐ 지원 | Redis |
| **동시성 안정성** | ⭐⭐⭐⭐ 안정 | ⭐⭐⭐⭐⭐ 매우 안정 | 동등 |
| **구현 복잡도** | ⭐⭐⭐⭐⭐ 매우 간단 | ⭐⭐⭐ 보통 | HashMap |

---

## 💡 결론 및 권장사항

### ConcurrentHashMap을 사용해야 하는 경우

✅ 단일 서버 환경
✅ 극도의 저지연(1-5μs) 요구
✅ 읽기 집약적 워크로드 (99%+ 읽기)
✅ 서버 재시작이 거의 없음
❌ 분산 환경 불필요

### Redis Cache-Aside를 사용해야 하는 경우

✅ **다중 서버 환경 (분산 시스템)** ← **현재 프로젝트**
✅ 메모리 자동 관리 필요 (TTL)
✅ 데이터 영속성 옵션 필요
✅ 세션 공유 필요
✅ 확장성 고려 (Scale-Out)

---

## 🚀 현재 프로젝트에 Redis를 선택한 이유

### 1. **분산 환경 대비**
```
GameDataServer (서버1) ─┐
                        ├─→ Redis ←─ 세션 공유
GameDataServer (서버2) ─┘
```

### 2. **메모리 자동 관리**
```java
// ConcurrentHashMap: 수동으로 메모리 관리 필요
map.entrySet().removeIf(entry -> isExpired(entry));

// Redis: TTL 기반 자동 삭제
redis.opsForValue().set(key, value, Duration.ofHours(24));
```

### 3. **세션 버전 무효화 전략**
- 로그인 시 버전 증가 → 모든 서버에서 즉시 반영
- ConcurrentHashMap은 서버 간 동기화 불가

### 4. **운영 안정성**
- Redis 장애 시에도 DB로 폴백 가능 (Cache-Aside 패턴)
- ConcurrentHashMap은 서버 메모리 장애 시 복구 불가

---

## 📝 테스트 실행 예시

```bash
# Redis 실행 확인
redis-cli ping
# 응답: PONG

# 테스트 실행
./gradlew test --tests SessionVersionPerformanceTest --info

# 결과 확인
cat build/test-results/test/TEST-*.xml
```

---

## 🔍 추가 분석 도구

### 1. Redis 모니터링

```bash
# Redis 명령어 모니터링
redis-cli monitor

# 메모리 사용량 확인
redis-cli info memory

# 키 개수 확인
redis-cli dbsize
```

### 2. JVM 힙 덤프 분석

```bash
# 힙 덤프 생성
jmap -dump:format=b,file=heap.bin <pid>

# 분석 (Eclipse MAT, VisualVM 등 사용)
```

---

## 📚 참고 자료

- [Redis Cache-Aside Pattern](https://redis.io/docs/manual/patterns/cache-aside/)
- [Spring Data Redis](https://docs.spring.io/spring-data/redis/docs/current/reference/html/)
- [ConcurrentHashMap Performance](https://docs.oracle.com/javase/8/docs/api/java/util/concurrent/ConcurrentHashMap.html)

---

## 🤝 기여

테스트 결과나 개선 사항이 있다면 이슈를 등록해주세요!
