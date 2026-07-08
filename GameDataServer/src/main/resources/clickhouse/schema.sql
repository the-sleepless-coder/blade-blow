-- ClickHouse DW 스키마 (database: game_dw)
-- 적용:  docker exec -i <clickhouse> clickhouse-client -mn < schema.sql
--
-- 설계(A): 최종 통계(avg/p95)를 미리 만들지 않고 "경기당 fact"까지만 집계해 둔다.
--   - 명중률/데미지는 (matchId, attackerId, weapon) 경기 단위로 롤업
--   - 시간 묶기(시간당/일자/주별)와 avg/p95는 조회 시점에 ts로 버킷팅하여 계산
--   - 분위수(p95)가 항상 원본 경기 fact에서 새로 계산되므로 어떤 버킷이든 정확

CREATE DATABASE IF NOT EXISTS game_dw;

-- ============================================================
-- 1) 원본 데미지 이벤트 (hit 로그)  ← dw-group consumer가 INSERT
-- ============================================================
CREATE TABLE IF NOT EXISTS game_dw.damage_events
(
    matchId     UInt32,
    attackerId  UInt32,
    hitId       UInt32,
    damage      Int32,
    weapon      LowCardinality(String),
    ts          DateTime
)
ENGINE = MergeTree()
PARTITION BY toYYYYMM(ts)
ORDER BY (matchId, attackerId, weapon, ts);

-- ============================================================
-- 2) 무기별 발사 수 (match summary)  ← match-summary dw consumer가 INSERT
--    ts = 경기 종료시각 → 조회 시 시간당/일자 버킷팅의 기준
--    ReplacingMergeTree(ts): 같은 (matchId,userId,weapon) 재삽입 시 머지 때 1건으로 정리(멱등)
-- ============================================================
CREATE TABLE IF NOT EXISTS game_dw.match_weapon_stats
(
    matchId     UInt32,
    userId      UInt32,
    weapon      LowCardinality(String),
    shotsFired  UInt32,
    ts          DateTime DEFAULT now()
)
ENGINE = ReplacingMergeTree(ts)
ORDER BY (matchId, userId, weapon);

-- ============================================================
-- 3) 경기 × 유저 × 무기 단위 데미지 롤업 (명중 횟수, 누적 데미지)
--    grain에 시간(hour)을 넣지 않는다 → match_weapon_stats와 1:1 JOIN 되고,
--    시간 묶기는 조회 때 match_weapon_stats.ts로 수행
-- ============================================================
CREATE TABLE IF NOT EXISTS game_dw.damage_match_user_weapon
(
    matchId      UInt32,
    attackerId   UInt32,
    weapon       LowCardinality(String),
    hits         AggregateFunction(count),
    total_damage AggregateFunction(sum, Int32)
)
ENGINE = AggregatingMergeTree()
ORDER BY (matchId, attackerId, weapon);

CREATE MATERIALIZED VIEW IF NOT EXISTS game_dw.damage_match_user_weapon_mv
TO game_dw.damage_match_user_weapon
AS
SELECT
    matchId,
    attackerId,
    weapon,
    countState()      AS hits,
    sumState(damage)  AS total_damage
FROM game_dw.damage_events
GROUP BY matchId, attackerId, weapon;
