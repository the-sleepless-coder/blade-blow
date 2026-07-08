package org.ssafy.gamedataserver.entity.ingame;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "damage_events")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DamageEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private int matchId;

    @Column(nullable = false)
    private int attackerId;

    @Column(nullable = false)
    private int hitId;

    @Column(nullable = false)
    private int damage;

    @Column
    private String weapon;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime ts;
}
