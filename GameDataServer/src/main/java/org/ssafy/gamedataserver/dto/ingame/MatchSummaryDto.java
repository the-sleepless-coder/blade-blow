package org.ssafy.gamedataserver.dto.ingame;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class MatchSummaryDto {

    private int matchId;
    private int userId;
    private List<WeaponStatDto> weaponStats;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WeaponStatDto {
        private String weapon;
        private int shotsFired;
    }
}