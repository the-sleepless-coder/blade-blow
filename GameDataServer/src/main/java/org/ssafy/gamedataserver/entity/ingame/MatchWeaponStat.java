package org.ssafy.gamedataserver.entity.ingame;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "match_weapon_stats",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_match_user_weapon",
                columnNames = {"match_id", "user_id", "weapon"}))
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MatchWeaponStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false)
    private int matchId;

    @Column(name = "user_id", nullable = false)
    private int userId;

    @Column(nullable = false, length = 32)
    private String weapon;

    @Column(name = "shots_fired", nullable = false)
    private int shotsFired;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}