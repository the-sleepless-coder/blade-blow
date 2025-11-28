package org.ssafy.gamedataserver.dto.ingame;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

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
public class WeaponCountDto {
	// Sky Dive로 Enum에서 공백 처리하기
	// Wand, Knife, Bow, SuddenDeath, SkyDive
	enum WeaponType{
		// DB에서 문자열 / JSON 문자열
		Wand("Wand"),
		Knife("Knife"),
		Bow("Bow"),
		SuddenDeath("SuddenDeath"),
		SkyDive("Sky Dive");
		
		private final String jsonValue;
		
		WeaponType(String jsonvalue){
			this.jsonValue = jsonvalue;
		}

		// 직렬화
		// DTO -> JSON 값 가져오기
		@JsonValue
		public String getJsonValue() {
			return jsonValue;
		}
		
		
		// 역직렬화
		// JSON -> DTO 값 가져오기
		@JsonCreator
		public static WeaponType jsonToEnum(String value) {
			for(WeaponType type: values()) {
				if(type.jsonValue.equalsIgnoreCase(value)) {
					return type;
				}
				
			}
			throw new IllegalArgumentException("Unknown weapon" + value);
		} 
		
	}
	
	// weapon: String
	private String weapon;
	
	// total_count: Long
	private long totalCount;
}
