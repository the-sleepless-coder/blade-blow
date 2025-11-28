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
public class MonthlyHourDto {
	
	private String month;
	private List<HourDto> hourInfo;
	
	@Getter
	@Setter
	@AllArgsConstructor
	@NoArgsConstructor
	public static class HourDto{
		private int hour;
		private int count;
		private String des;
	}
	
}
