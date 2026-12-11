package com.commitmate.backend.skill;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Skill", description = "기술 목록·검색")
@RestController
@RequestMapping("/api/skills")
public class SkillController {
    private final SkillService skillService;

    public SkillController(SkillService skillService) {
        this.skillService = skillService;
    }

    @Operation(summary = "기술 검색", description = "이름에 keyword가 들어간 기술 (대소문자 무시, id순). keyword가 없으면 전체. 로그인 없이 호출 가능.")
    @GetMapping
    public List<SkillResponse> search(@RequestParam(required = false) String keyword) {
        return skillService.search(keyword); // 서비스가 찾은 목록을 그대로 응답 (200 OK)
    }
}
