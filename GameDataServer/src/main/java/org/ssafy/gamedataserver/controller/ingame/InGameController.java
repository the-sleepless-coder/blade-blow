package org.ssafy.gamedataserver.controller.ingame;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.ssafy.gamedataserver.dto.ingame.DamageDto;
import org.ssafy.gamedataserver.service.ingame.InGameService;

import io.swagger.v3.oas.annotations.Operation;

// End-point URL 막아놓기
@RestController
@RequestMapping("/api/ingame")
public class InGameController {
	
	// Service Instance 주입
	private final InGameService service;
	
	public InGameController(InGameService service) {
		this.service = service;
	}
	
	@GetMapping("/test")
	public String test(){
		return "Test Succeeded";
	}
	
	@PostMapping("/killSave")
	@Operation(summary = "히트 데이터 Redis에 저장" , description = "Damage를 입히는 요청 -> Redis로 송신")
	public ResponseEntity<?> postHit(@RequestBody DamageDto damageRequest){
		
		// 해당 유저가 로그인을 했을 때만 로그를 보낸다. 
		// attackerId/ hitId 중에 하나의 session이라도 존재할 때만 로그를 보내도록 한다.
		boolean result = service.saveRedis(damageRequest);
		
		if(result) {
			return ResponseEntity.ok("Saved in Redis");			
		}else {
			return ResponseEntity.status(HttpStatus.NO_CONTENT)
								.body("Session Not found");
		}
		
	}
	
	// Leaderboard
	// 변수를 넣어서 월별로 데이터를 가져올 수 있게 해야겠다.
	// 게임 전체에 대한 정보
	// 최대 사용 무기
	// 사용자 이용 시간 대
	// 가장 많이 이용하는 모드
	@GetMapping("/gameInfo")
	@Operation(summary = "게임 전체 유저에 대한 정보" , description = " 게임 전체에서 최대 사용 무기, 사용자 주 사용 시간대 등 ")
	public ResponseEntity<?> getHit(){
		
		//service.getGameInfo();
		
		// var result = service.getMostKillInfo();
		// var result = service.getMostTimeInfo();
		var result = service.getMostModeInfo();
		
		return ResponseEntity.status(HttpStatus.OK).body(result);
	}
	
	
	
	
}
