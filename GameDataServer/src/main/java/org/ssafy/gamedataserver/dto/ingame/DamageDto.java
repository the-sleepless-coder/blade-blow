package org.ssafy.gamedataserver.dto.ingame;

import jakarta.validation.constraints.Positive;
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
public class DamageDto {
	@Positive
	private int matchId;
	@Positive
	private int attackerId;
	@Positive
	private int hitId;

	private int damage;
	
	private String weapon;
	
	private Long ttlSeconds;
	
	private Long timeStamp;

}
