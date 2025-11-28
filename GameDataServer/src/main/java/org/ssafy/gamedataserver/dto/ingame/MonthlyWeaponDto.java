package org.ssafy.gamedataserver.dto.ingame;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class MonthlyWeaponDto {
	// month: yy-mm
	private String month;
	
	// [{weapon: string, total_count: int}]
	private List<WeaponCountDto> ranking;
	
}
