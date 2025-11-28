package org.ssafy.gamedataserver.dto.ingame;

import java.util.List;
import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
public class InGameDto {
	// 킬 수 높은 무기 순위  
	private List<WeaponCountDto> weaponRank;
	
	// 시간대별 이용자 수
	private Map<String, Integer> timeRank;
	
	// 가장 높은 모드 순위
	private List<String> modeRank;
}
