package org.ssafy.gamedataserver.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.ssafy.gamedataserver.entity.ingame.DamageEvent;

public interface DamageEventRepository extends JpaRepository<DamageEvent, Long> {
}