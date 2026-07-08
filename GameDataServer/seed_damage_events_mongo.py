"""
100만 건 DamageEvent MongoDB 시드 스크립트
MySQL 집계 성능 비교용

구조:
  - 기간        : 2026-06-16 ~ 2026-06-22 (7일)
  - 유저        : 1 ~ 4,000 (정수 ID)
  - 매치/일     : [3, 4, 3, 4, 4, 3, 4] → 총 25매치
  - 라운드/매치 : 10라운드
  - 총 이벤트   : 4,000 × 25 × 10 = 1,000,000건

인덱스:
  - { attackerId: 1, ts: 1 }  → 유저 공격 이력 + 시간 범위 필터
  - { hitId: 1, ts: 1 }       → 유저 피격 이력 + 시간 범위 필터
  - { ts: 1 }                  → TTL 인덱스 (expireAfterSeconds 설정 시)

실행 전: pip install pymongo
"""

import random
import sys
import time
from datetime import datetime, timedelta, timezone

try:
    from pymongo import MongoClient, ASCENDING
except ImportError:
    sys.exit("pymongo 미설치. 실행 전: pip install pymongo")

# ── DB 설정 ───────────────────────────────────────────────────────────────────
MONGO_URI = "mongodb://localhost:27017"
DB_NAME   = "appdb"
COLL_NAME = "damage_events"

# ── 파라미터 ──────────────────────────────────────────────────────────────────
NUM_USERS       = 4_000
NUM_DAYS        = 7
START_DATE      = datetime(2026, 6, 16, tzinfo=timezone.utc)
ROUNDS_PER_MATCH = 10
WEAPONS         = ["SWORD", "BOW", "WAND"]
BATCH_SIZE      = 5_000

MATCHES_PER_DAY = [3, 4, 3, 4, 4, 3, 4]


def generate_match_events(match_id: int, users: list, date: datetime) -> list:
    events = []
    n = len(users)
    for _ in range(ROUNDS_PER_MATCH):
        shuffled = users[:]
        random.shuffle(shuffled)
        for i, hit_user in enumerate(shuffled):
            atk = shuffled[(i + 1) % n]
            ts  = date + timedelta(seconds=random.randint(0, 86_399))
            events.append({
                "matchId":    match_id,
                "attackerId": atk,
                "hitId":      hit_user,
                "damage":     random.randint(1, 150),
                "weapon":     random.choice(WEAPONS),
                "ts":         ts,
            })
    return events


def create_indexes(collection) -> None:
    print("인덱스 생성 중...")
    # 공격자 기준 커버링 인덱스: attackerId 등치 + ts 범위 + matchId/damage 커버링
    # → GROUP BY match_id + SUM(damage) 쿼리에서 도큐먼트 조회 없이 인덱스만으로 완결
    collection.create_index(
        [("attackerId", ASCENDING), ("ts", ASCENDING), ("matchId", ASCENDING), ("damage", ASCENDING)],
        name="idx_cov_attacker"
    )
    # 피격자 기준 커버링 인덱스
    collection.create_index(
        [("hitId", ASCENDING), ("ts", ASCENDING), ("matchId", ASCENDING), ("damage", ASCENDING)],
        name="idx_cov_hit"
    )
    # TTL 인덱스: 45일 후 자동 삭제
    collection.create_index([("ts", ASCENDING)],
                            name="idx_ts_ttl",
                            expireAfterSeconds=3_888_000)
    print("인덱스 생성 완료.\n")


def main() -> None:
    random.seed(42)

    users = list(range(1, NUM_USERS + 1))

    print(f"MongoDB 연결 중... ({MONGO_URI})")
    client = MongoClient(MONGO_URI)
    coll   = client[DB_NAME][COLL_NAME]

    count = coll.estimated_document_count()
    if count > 0:
        print(f"기존 데이터 {count:,}건 존재. 삽입 건너뜀.")
        client.close()
        return

    create_indexes(coll)

    total    = 0
    batch    = []
    match_id = 1
    t_start  = time.perf_counter()

    print(f"시드 생성 시작: {NUM_USERS:,}명 × 25매치 × {ROUNDS_PER_MATCH}라운드 = 1,000,000건\n")

    for day_idx in range(NUM_DAYS):
        date      = START_DATE + timedelta(days=day_idx)
        n_matches = MATCHES_PER_DAY[day_idx]
        day_count = 0

        for _ in range(n_matches):
            for doc in generate_match_events(match_id, users, date):
                batch.append(doc)
                day_count += 1

                if len(batch) >= BATCH_SIZE:
                    coll.insert_many(batch, ordered=False)
                    total += len(batch)
                    batch = []
                    elapsed = time.perf_counter() - t_start
                    print(f"\r  {total:>10,}건 삽입됨... ({elapsed:.1f}s)", end="", flush=True)

            match_id += 1

        print(f"\n[{date.date()}] {n_matches}매치 / {day_count:,}건")

    if batch:
        coll.insert_many(batch, ordered=False)
        total += len(batch)

    elapsed = time.perf_counter() - t_start
    print(f"\n완료! 총 {total:,}건 삽입됨. 소요 시간: {elapsed:.1f}s")

    # ── MySQL과 1:1 비교용 집계 쿼리 ─────────────────────────────────────────
    client.close()


def bench() -> None:
    """집계 쿼리 + explain만 실행 (삽입 없음). python seed_damage_events_mongo.py --bench"""
    client = MongoClient(MONGO_URI)
    coll   = client[DB_NAME][COLL_NAME]

    DATE_FROM = datetime(2026, 6, 21, tzinfo=timezone.utc)
    DATE_TO   = datetime(2026, 6, 22, tzinfo=timezone.utc)

    # MySQL:
    #   SELECT match_id, COUNT(*) AS attack_count, SUM(damage) AS total_damage
    #   FROM damage_events
    #   WHERE attacker_id = 229
    #     AND ts >= '2026-06-21' AND ts < '2026-06-22'
    #   GROUP BY match_id;
    print("── MySQL 1:1 비교 집계 쿼리 ──")
    t = time.perf_counter()
    result = list(coll.aggregate([
        {"$match": {"attackerId": 229, "ts": {"$gte": DATE_FROM, "$lt": DATE_TO}}},
        {"$group": {"_id": "$matchId", "attackCount": {"$sum": 1}, "totalDamage": {"$sum": "$damage"}}},
        {"$sort": {"_id": 1}}
    ]))
    print(f"[경기별 공격 횟수/총 데미지] attackerId=229, 2026-06-21  →  {(time.perf_counter()-t)*1000:.2f}ms")
    for r in result:
        print(f"  matchId={r['_id']:>4}  attackCount={r['attackCount']}  totalDamage={r['totalDamage']}")

    print("\n── explain (totalDocsExamined=0 이면 커버링 동작) ──")
    plan = client[DB_NAME].command(
        "aggregate", COLL_NAME,
        pipeline=[
            {"$match": {"attackerId": 229, "ts": {"$gte": DATE_FROM, "$lt": DATE_TO}}},
            {"$group": {"_id": "$matchId", "attackCount": {"$sum": 1}, "totalDamage": {"$sum": "$damage"}}}
        ],
        explain=True,
        cursor={}
    )
    s = plan.get("executionStats", {})
    print(f"  totalDocsExamined  : {s.get('totalDocsExamined', 'N/A')}")
    print(f"  totalKeysExamined  : {s.get('totalKeysExamined', 'N/A')}")
    print(f"  executionTimeMillis: {s.get('executionTimeMillis', 'N/A')}ms")

    client.close()


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "--bench":
        bench()
    else:
        main()
