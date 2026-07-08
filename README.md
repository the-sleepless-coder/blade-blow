# Blade & Blow — The Combat-Log Analytics Pipeline

**Blade & Blow**는 프로젝트를 통해 칼, 활, 마법의 3개 무기 중 하나를 선택하여 사용자들과 대전하는 게임입니다. 

해당 프로젝트에서 사용자 피격 로직 / 연속킬에 따른 보너스 데미지 및 무기 밸런스 패치를 위한 실시간 분석 파이프라인을 구현했습니다. 

게임 서버가 공격/피격 이벤트를 발행하면, 파이프라인이 이를 Kafka로 수집하고 MongoDB에 원본 그대로 적재한 뒤 ClickHouse에서 경기별/사용자별 통계로 집계합니다.

## Overview

이 레포는 게임 서버에서 발생하는 대량의 전투 로그를 유실 없이 수집하고, 원본 보존과 분석 집계를 분리된 저장소에서 처리하는 이벤트 기반 백엔드를 다룹니다.

## Category — Where Blade & Blow Sits

이 프로젝트는 데이터 아키텍처 관점에서 **ETL (Extract-Transform-Load)파이프라인**을 구현했습니다.

| 단계 | 담당 | 역할 |
|---|---|---|
| **Extract** | Unity + REST API + Kafka | 전투/경기 이벤트 발행 및 수집 |
| **Transform** | ClickHouse MV (damage_events_user_hourly) | 적재 시점 시간별 자동 집계 + match_weapon_stats JOIN |
| **Load** | Consumer Group 이원화 (mongo-group / dw-group) | MongoDB 원본 + ClickHouse 분석 테이블 병렬 적재 |
| Serve | Grafana + Stats API | 대시보드 시각화 및 통계 조회 |

원본이 필요하면 MongoDB, 실시간 집계는 필요하면 ClickHouse를 통해 구현했습니다.

## Key Features

- **Game Log Collection** — 게임 중 발생하는 공격/피격 로그를 Kafka 이벤트로 발행
- **MongoDB Log Storage** — Consumer가 이벤트를 소비해 원본 로그를 스키마 유연하게 보존
- **ClickHouse Analytics** — 경기별 공격량/피격량, 사용자별 통계를 Materialized View로 집계
- **Redis State Management** — 중복 처리 방지 및 경기 진행 중 임시 상태 관리

## Data Flow

```
Unity ──→ POST /damageSave
              ↓
         Kafka  game.damage.events
              ├──→ mongo-group  → DamageMongoConsumer    → MongoDB damage_events      (원본)
              └──→ dw-group     → DamageEventDwConsumer  → ClickHouse damage_events      (분석)

Unity ──→ POST /matchSummary
              ↓
         Kafka  game.match.summary
              ├──→ MatchSummaryMongoConsumer → MongoDB shoot_events        (원본)
              └──→ MatchSummaryDwConsumer    → ClickHouse match_weapon_stats  (분석)

ClickHouse  damage_events
              ↓  (Materialized View)
         damage_events_user
              ↓  JOIN match_weapon_stats
              ↓
         Grafana 대시보드
```

하나의 토픽을 두 Consumer Group이 독립적으로 소비합니다 — 같은 이벤트 스트림이 원본 적재 경로(MongoDB)와 분석 적재 경로(ClickHouse)로 갈라지고, 한쪽 장애가 다른 쪽 소비에 영향을 주지 않습니다.

## Repository Structure

```
blade-blow/                  (branch: server/131/ETL)
├── GameDataServer/          # Spring Boot 데이터 서버 (org.ssafy.gamedataserver)
│   ├── config/              # Kafka · ClickHouse · Mongo · Security · Scheduling 설정
│   ├── controller/          # ingame(로그 수집 API) · battle(통계 조회 API)
│   ├── kafka/               # Consumer 5종 — Damage/MatchSummary/Kill × 원본(MongoDB)/분석(ClickHouse)
│   ├── service/             # InGameService · FlushService · KillEvent 처리(TTL 관리 포함)
│   ├── dao/ · repository/   # 데이터 접근 계층
│   ├── entity/ · dto/       # battle · ingame · user 도메인
│   ├── security/            # JWT 인증 · SessionVersion 관리
│   ├── resources/           # 프로파일별 properties · clickhouse/schema.sql
│   └── test/                # ClickHouse 파이프라인 · SessionVersion 기능/성능 테스트
├── GameWeb/                 # TypeScript — 통계 조회 웹
├── ProjectSettings/         # Unity 프로젝트 설정
├── grafana/                 # Grafana 대시보드 설정
├── Jenkinsfile              # CI 파이프라인
├── docker-compose.yml       # Kafka · MongoDB · ClickHouse 인프라
└── README.md
```

## Design Patterns

| 패턴 | 설명 |
|---|---|
| **ELT** | 원본 선적재 후 분석 저장소에서 변환 — 재처리 가능성 확보 |
| **Polyglot Persistence** | 원본(MongoDB) / 집계(ClickHouse) / 상태(Redis) 역할 분리 |
| **Materialized View Aggregation** | ClickHouse AggregatingMergeTree로 적재 시점 자동 집계 |


## What I Learned
- 복합 인덱스를 통해 MySQL에서 쿼리 탐색 성능을 최적화하는 방법
- 이벤트 기반 아키텍처를 통해, MongoDB에 원본 로그 저장 / Clickhouse는 실시간 집계 용도로 사용
- 대량 로그를 **저장하는 것**과 **분석하는 것**은 다른 문제라는 점

## Tech Stack

```
Unity (Client) · Java 17 · Spring Boot · Kafka · MongoDB · ClickHouse · Redis
Grafana · TypeScript (Web) · Docker Compose · Jenkins
```

## License

None declared — personal project.
