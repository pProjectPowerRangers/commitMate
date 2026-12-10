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


    /**
     * 기술 번호들로 기술 엔티티를 찾는다 (프로필 수정에서 사용). 없는 번호는 결과에서 빠진다.
     * 엔티티를 그대로 주는 이유: User가 UserSkill을 만들 때 Skill 엔티티가 필요해서.
     */
    @Transactional(readOnly = true)
    public List<Skill> findAllByIds(List<Long> ids) {
        return skillRepository.findAllById(ids); // WHERE id IN (...) 한 번으로 가져온다
    }
}
