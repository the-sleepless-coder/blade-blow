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
public class MonthlyModeDto {
	
	private String month;
	private List<ModeDto> ranking ;
	
	@Getter
	@Setter
	@AllArgsConstructor
	@NoArgsConstructor
	public static class ModeDto{
		private String mode;
		private long count;
	}
}
