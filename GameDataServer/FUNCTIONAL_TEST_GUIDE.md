# Redis Cache-Aside 기능 검증 테스트

## 🎯 테스트 목적

**"왜 Redis가 필요한가?"**를 증명하기 위한 기능 검증 테스트입니다.

성능이 아닌 **기능적 필요성**에 초점을 맞춥니다.

---

## 📋 증명하려는 핵심 기능

### ✅ 1. 다중 기기 로그인 차단
- 다른 기기에서 로그인 시 기존 토큰 무효화
- ConcurrentHashMap: 단일 서버에서만 가능
- **Redis: 모든 서버에서 즉시 반영** ⭐

### ✅ 2. 분산 환경 세션 공유
- 여러 서버(인스턴스)가 동일한 세션 정보 공유
- ConcurrentHashMap: 각 서버마다 독립적인 메모리
- **Redis: 중앙 집중식 세션 저장소** ⭐

### ✅ 3. 로그인 사용자만 로그 적재
- 세션 존재 여부로 로그인 검증
- ConcurrentHashMap: 세션 메타데이터 저장 불가
- **Redis: Set, TTL 등 풍부한 자료구조** ⭐

### ✅ 4. 서버 재시작/장애 복구
- 서버 재시작 후 세션 복구
- ConcurrentHashMap: 메모리 유실 → Cache Stampede
- **Redis: Cache-Aside 패턴 + 옵셔널 영속화** ⭐

---

## 🧪 테스트 시나리오

### 1️⃣ 다중 기기 로그인 차단

#### 테스트 1-1: Redis - 다른 기기 로그인 시 기존 토큰 무효화

```
📱 기기1에서 로그인
  └─ 서버 버전: 1
  └─ 토큰1 (version=1) 발급

💻 기기2에서 로그인 (같은 계정)
  └─ 서버 버전: 2로 증가
  └─ 토큰2 (version=2) 발급

📱 기기1에서 API 요청
  └─ 토큰1 (version=1) != 서버 버전 (2)
  └─ ❌ 401 Unauthorized
```

**검증 결과:**
```
✅ Redis: 기기1 토큰 무효화 성공
→ 다중 기기 로그인 차단 가능
```

#### 테스트 1-2: ConcurrentHashMap - 단일 서버만 가능

```
⚠️ ConcurrentHashMap: 단일 서버에서만 동작
→ 서버1, 서버2가 있다면 각각 독립적인 HashMap
→ 사용자가 서버1에 로그인했지만, 서버2는 이를 알 수 없음
```

---

### 2️⃣ 분산 환경 세션 공유

#### 테스트 2-1: Redis - 여러 서버가 동일한 세션 공유

```
🖥️ 서버1: 사용자 로그인
  └─ Redis에 저장: user:user1:version = 1
  └─ Redis에 저장: user:user1:sessions = {session-123}

⏱️ 네트워크 지연 100ms

🖥️ 서버2: 사용자 세션 확인
  └─ Redis에서 조회: user:user1:version = 1 ✅
  └─ Redis에서 조회: user:user1:sessions 존재 ✅

🖥️ 서버3: 동일하게 확인 가능 ✅
```

**검증 결과:**
```
✅ Redis: 모든 서버가 동일한 세션 버전 공유
→ 로드밸런서 환경에서 어느 서버로 요청이 가도 OK
```

#### 테스트 2-2: ConcurrentHashMap - 분산 환경 불가

```
🖥️ 서버1: HashMap1 {user1 -> version 1}
🖥️ 서버2: HashMap2 {user1 -> version 0} (캐시 미스)

⚠️ 서버1과 서버2가 다른 버전을 봄
→ 사용자가 서버1에서 로그인 후, 서버2로 요청하면 세션 불일치
```

---

### 3️⃣ 로그인 사용자만 로그 적재

#### 테스트 3-1: Redis - 세션 존재 여부로 검증

```java
// InGameService.java의 핵심 로직
boolean attackerExists = redis.hasKey("user:attacker:sessions");
boolean victimExists = redis.hasKey("user:victim:sessions");

if (attackerExists && victimExists) {
    // ✅ 둘 다 로그인 → 로그 저장
    redis.opsForList().leftPush(logKey, logData);
} else {
    // ❌ 하나라도 비로그인 → 로그 저장 거부
    return false;
}
```

**시나리오별 결과:**

| 공격자 세션 | 피격자 세션 | 로그 저장 | 이유 |
|------------|------------|----------|------|
| ❌ 없음 | ❌ 없음 | 거부 | 봇끼리 전투 |
| ✅ 있음 | ❌ 없음 | 거부 | 유저가 봇 공격 (통계 왜곡) |
| ❌ 없음 | ✅ 있음 | 거부 | 봇이 유저 공격 (통계 왜곡) |
| ✅ 있음 | ✅ 있음 | **저장** | **실제 유저 간 전투** ✅ |

**검증 결과:**
```
✅ Redis: AND 조건으로 실제 유저 간 전투 데이터만 수집
→ 봇 vs 유저 데이터 필터링으로 통계 신뢰성 향상
```

#### 테스트 3-2: ConcurrentHashMap - 세션 정보 저장 불가

```
⚠️ ConcurrentHashMap의 한계:
1. 버전 번호만 저장 (user:version)
2. 세션 메타데이터 저장 불가 (jti, ip, ua 등)
3. user:{username}:sessions 같은 Set 자료구조 사용 불가
4. TTL 기반 자동 만료 불가

→ 로그인 여부를 확인하려면 별도의 자료구조 추가 필요
→ 결국 Redis의 기능을 ConcurrentHashMap으로 재구현해야 함
```

---

### 4️⃣ 서버 재시작/장애 복구

#### 테스트 4-1: Redis - Cache-Aside 패턴으로 복구

```
1단계: 로그인
  └─ DB: user.session_version = 1
  └─ Redis: user:user1:version = 1 (TTL: 24h)

2단계: 서버 재시작 (Redis 캐시만 삭제)
  └─ Redis: user:user1:version 삭제됨

3단계: Cache-Aside 패턴
  └─ Redis 조회 → 캐시 미스
  └─ DB 조회 → version = 1
  └─ Redis 재캐싱 → user:user1:version = 1 ✅
```

**검증 결과:**
```
✅ Redis: DB가 원본 저장소이므로 복구 가능
✅ Cache-Aside 패턴으로 자동 재캐싱
```

#### 테스트 4-2: ConcurrentHashMap - 메모리 유실

```
1단계: 로그인
  └─ DB: version = 1
  └─ HashMap: {user1 -> 1}

2단계: 서버 재시작
  └─ HashMap: {} (비어있음)

3단계: 대량의 DB 조회 발생 (Cache Stampede)
  └─ 모든 사용자가 동시에 DB 접근
  └─ DB 부하 급증 ⚠️
```

**검증 결과:**
```
⚠️ ConcurrentHashMap:
1. 서버 재시작 시 모든 캐시 유실
2. 재시작 직후 Cache Stampede 발생
3. 세션 메타데이터 복구 불가

✅ Redis: 옵셔널로 영속화(RDB/AOF) 가능
→ 재시작 후에도 캐시 유지 가능
```

---

### 5️⃣ 동시성 & Race Condition

#### 테스트 5-1: Redis - 다중 서버에서 동시 로그인

```
10개 서버에서 동시에 같은 사용자 로그인 처리

🖥️ 서버1 → Redis → DB: version++ (1)
🖥️ 서버2 → Redis → DB: version++ (2)
...
🖥️ 서버10 → Redis → DB: version++ (10)

최종 결과: version = 10 ✅ (정확히 10번 증가)
```

**검증 결과:**
```
✅ Redis + @Transactional: 동시성 제어 성공
→ DB 트랜잭션으로 정확한 버전 관리
```

#### 테스트 5-2: ConcurrentHashMap - 단일 JVM만 안전

```
단일 JVM 내 10개 스레드 → ✅ 안전

하지만 여러 JVM(서버)에서 동시 접근 시:
🖥️ 서버1: DB 조회 (version=0) → 1로 증가
🖥️ 서버2: DB 조회 (version=0) → 1로 증가 (동시 읽기)
최종 결과: version = 1 ❌ (2가 되어야 함)

→ Redis는 단일 지점에서 모든 요청 처리하므로 안전
```

---

## 🚀 테스트 실행 방법

### 사전 준비

```bash
# Redis 실행
docker run -d -p 6379:6379 --name redis-test redis:latest

# 또는 로컬 Redis
redis-server
```

### 테스트 실행

```bash
# 전체 기능 테스트
./gradlew test --tests SessionVersionFunctionalTest

# 특정 기능만 테스트
./gradlew test --tests SessionVersionFunctionalTest.redis_multiDeviceLogin_invalidatesOldToken
./gradlew test --tests SessionVersionFunctionalTest.redis_distributedEnvironment_sessionSharing
./gradlew test --tests SessionVersionFunctionalTest.redis_onlyLoggedInUsers_canSaveLog
```

---

## 📊 테스트 결과 요약

### ConcurrentHashMap의 한계

| 기능 | 지원 여부 | 비고 |
|------|----------|------|
| 다중 기기 차단 | ⚠️ 단일 서버만 | 분산 환경 불가 |
| 세션 공유 | ❌ 불가능 | 각 서버마다 독립적 |
| 로그인 검증 | ⚠️ 제한적 | 별도 구현 필요 |
| 서버 재시작 복구 | ⚠️ Cache Stampede | 메모리 유실 |
| 동시성 제어 | ⚠️ 단일 JVM만 | 분산 환경 Race Condition |

### Redis의 장점

| 기능 | 지원 여부 | 비고 |
|------|----------|------|
| 다중 기기 차단 | ✅ 완벽 지원 | 모든 서버에서 즉시 반영 |
| 세션 공유 | ✅ 완벽 지원 | 중앙 집중식 저장소 |
| 로그인 검증 | ✅ 완벽 지원 | Set, TTL 등 풍부한 자료구조 |
| 서버 재시작 복구 | ✅ 완벽 지원 | Cache-Aside + 옵셔널 영속화 |
| 동시성 제어 | ✅ 완벽 지원 | 단일 지점에서 처리 |

---

## 💡 결론

### ConcurrentHashMap을 사용하면?

```
❌ 서버를 Scale-Out할 수 없음 (분산 환경 불가)
❌ 다른 기기에서 로그인 시 기존 토큰 무효화 안 됨
❌ 로그인 여부 검증을 위한 별도 구현 필요
❌ 서버 재시작 시 Cache Stampede 위험
```

### Redis를 사용하면?

```
✅ 여러 서버로 Scale-Out 가능 (분산 환경 지원)
✅ 다중 기기 로그인 차단 (세션 버전 무효화)
✅ 로그인 사용자만 로그 적재 (세션 존재 검증)
✅ 서버 재시작 시 안정적 복구 (Cache-Aside 패턴)
✅ TTL 기반 자동 메모리 관리
```

---

## 🎯 핵심 증명 사항

이 테스트는 다음을 증명합니다:

1. **분산 환경 필수**: 여러 서버에서 세션을 공유해야 함
2. **세션 무효화 전략**: 다중 기기 로그인 차단 필요
3. **로그 신뢰성**: 로그인 사용자만 로그 적재로 통계 품질 향상
4. **운영 안정성**: 서버 재시작 시에도 안정적 복구

→ **Redis는 선택이 아닌 필수**입니다.

---

## 📈 실제 프로덕션 시나리오

```
[로드밸런서]
     │
     ├─→ [GameDataServer 1] ──┐
     │                         │
     ├─→ [GameDataServer 2] ──┼─→ [Redis] ─→ [MySQL]
     │                         │
     └─→ [GameDataServer 3] ──┘

✅ 사용자가 어느 서버로 요청이 가든 동일한 세션 정보 공유
✅ 서버 1개 다운되어도 다른 서버에서 정상 서비스
✅ 트래픽 증가 시 서버 추가만으로 확장 가능
```

ConcurrentHashMap으로는 위 구조를 구현할 수 없습니다.
