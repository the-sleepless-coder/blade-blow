package org.ssafy.gamedataserver.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.ssafy.gamedataserver.entity.ingame.MatchWeaponStat;

public interface MatchWeaponStatRepository extends JpaRepository<MatchWeaponStat, Long> {

    // matchSummary는 매치 종료 시 확정되는 불변 값.
    // (match_id, user_id, weapon) UNIQUE 기준으로, Kafka at-least-once 재처리 시
    // 중복이 들어오면 INSERT IGNORE가 예외 없이 그냥 건너뛴다.
    @Transactional
    @Modifying
    @Query(value = "INSERT IGNORE INTO match_weapon_stats (match_id, user_id, weapon, shots_fired) " +
            "VALUES (:matchId, :userId, :weapon, :shotsFired)", nativeQuery = true)
    void insertIgnore(@Param("matchId") int matchId,
                      @Param("userId") int userId,
                      @Param("weapon") String weapon,
                      @Param("shotsFired") int shotsFired);
}
