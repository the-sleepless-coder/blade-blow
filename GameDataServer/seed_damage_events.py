"""
100만 건 DamageEvent 시드 스크립트

구조:
  - 기간        : 2026-06-16 ~ 2026-06-22 (7일)
  - 유저        : 1 ~ 4,000 (정수 ID)
  - 매치/일     : [3, 4, 3, 4, 4, 3, 4] → 총 25매치
  - 라운드/매치 : 10라운드 (공격 10회 + 피격 10회)
  - 하루 통계   : 3매치 → 30회 / 4매치 → 40회 공격·피격
  - 총 이벤트   : 4,000 × 25 × 10 = 1,000,000건 정확히

페어링 방식 (라운드당):
  - 유저 목록을 랜덤 셔플
  - 1칸 rotation: users[i+1]이 users[i]를 공격
  - 10라운드 → 모든 유저가 정확히 공격 10회, 피격 10회
  - attacker_id ≠ hit_id 수학적으로 보장

실행 전: pip install pymysql
"""

import random
import sys
from datetime import datetime, timedelta

try:
    import pymysql
except ImportError:
    sys.exit("pymysql 미설치. 실행 전: pip install pymysql")

# ── DB 설정 ───────────────────────────────────────────────────────────────────
DB_CONFIG = {
    "host": "localhost",
    "port": 3306,
    "user": "json",
    "password": "jsonsvalue!",
    "database": "game_db",
    "charset": "utf8mb4",
    "autocommit": False,
}

# ── 파라미터 ──────────────────────────────────────────────────────────────────
NUM_USERS = 4_000
NUM_DAYS = 7
START_DATE = datetime(2026, 6, 16)
ROUNDS_PER_MATCH = 10
WEAPONS = ["SWORD", "BOW", "WAND"]
BATCH_SIZE = 5_000

# 3일×3매치 + 4일×4매치 = 25매치 → 4,000 × 25 × 10 = 1,000,000
MATCHES_PER_DAY = [3, 4, 3, 4, 4, 3, 4]

INSERT_SQL = """
    INSERT INTO damage_events (match_id, attacker_id, hit_id, damage, weapon, ts)
    VALUES (%s, %s, %s, %s, %s, %s)
"""


def generate_match_events(match_id: int, users: list, date: datetime) -> list:
    """
    10라운드 × (셔플 + 1칸 rotation) →
    모든 유저가 정확히 공격 10회, 피격 10회.
    attacker_id ≠ hit_id 보장.
    """
    events = []
    n = len(users)
    for _ in range(ROUNDS_PER_MATCH):
        shuffled = users[:]
        random.shuffle(shuffled)
        for i, hit_user in enumerate(shuffled):
            atk = shuffled[(i + 1) % n]
            ts = date + timedelta(seconds=random.randint(0, 86_399))
            events.append((
                match_id,
                atk,
                hit_user,
                random.randint(1, 150),
                random.choice(WEAPONS),
                ts.strftime("%Y-%m-%d %H:%M:%S"),
            ))
    return events


def main() -> None:
    random.seed(42)

    users = list(range(1, NUM_USERS + 1))

    print("DB 연결 중...")
    conn = pymysql.connect(**DB_CONFIG)
    cursor = conn.cursor()

    total = 0
    batch = []
    match_id = 1

    print(f"시드 생성 시작: {NUM_USERS:,}명 × 25매치 × {ROUNDS_PER_MATCH}라운드 = 1,000,000건\n")

    for day_idx in range(NUM_DAYS):
        date = START_DATE + timedelta(days=day_idx)
        n_matches = MATCHES_PER_DAY[day_idx]
        day_count = 0

        for _ in range(n_matches):
            for event in generate_match_events(match_id, users, date):
                batch.append(event)
                day_count += 1

                if len(batch) >= BATCH_SIZE:
                    cursor.executemany(INSERT_SQL, batch)
                    conn.commit()
                    total += len(batch)
                    batch = []
                    print(f"\r  {total:>10,}건 삽입됨...", end="", flush=True)

            match_id += 1

        print(f"\n[{date.date()}] {n_matches}매치 / {day_count:,}건")

    if batch:
        cursor.executemany(INSERT_SQL, batch)
        conn.commit()
        total += len(batch)

    cursor.close()
    conn.close()
    print(f"\n완료! 총 {total:,}건 삽입됨.")


if __name__ == "__main__":
    main()
