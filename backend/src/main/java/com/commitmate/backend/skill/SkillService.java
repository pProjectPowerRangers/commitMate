package com.commitmate.backend.skill;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SkillService {

    private final SkillRepository skillRepository;

    public SkillService(SkillRepository skillRepository){
        this.skillRepository = skillRepository;
    }

    //기술 검색. keyword가 없거나 공백뿐이면 전체 목록을 준다.
    @Transactional(readOnly = true)
    public List<SkillResponse> search(String keyword){
        List<Skill> skills;
        if (keyword == null || keyword.isBlank()) {
            skills = skillRepository.findAllByOrderByIdAsc();
        } else {
            skills = skillRepository.findByNameContainingIgnoreCaseOrderByIdAsc(keyword.trim());
        }
        return skills.stream() //목록의 데이터를 하나씩 처리할 수 있도록 스트림으로 변환
                .map(SkillResponse::from) //각 Skill을 SkillResponse로 변환
                .toList();  //변환된 결과를 다시 List로 수집
    }
}
