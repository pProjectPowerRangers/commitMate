package com.commitmate.backend.skill;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;


@Component
@Order(1) // 프로젝트 시드(ProjectDataInitializer, Order 2)가 기술을 이름으로 찾으므로 먼저 돈다
public class SkillDataInitializer implements ApplicationRunner {

    private final SkillRepository skillRepository;

    public SkillDataInitializer(SkillRepository skillRepository) {
        this.skillRepository = skillRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {

        if (skillRepository.count() > 0) {
            return;
        }

        List<Skill> skills = new ArrayList<>();

        addSkills(skills, SkillCategory.BACKEND,
                "Java", "Spring Boot", "Spring Data JPA", "Kotlin", "Node.js", "NestJS", "Express",
                "Django", "FastAPI", "Go", "MySQL", "PostgreSQL", "MongoDB", "Redis");

        addSkills(skills, SkillCategory.FRONTEND,
                "HTML/CSS", "JavaScript", "TypeScript", "React", "Next.js", "Vue.js",
                "Tailwind CSS", "React Native", "Flutter", "Swift");

        addSkills(skills, SkillCategory.DEVOPS,
                "Docker", "Kubernetes", "AWS", "GitHub Actions", "Linux", "Nginx");

        addSkills(skills, SkillCategory.AI_DATA,
                "Python", "PyTorch", "TensorFlow", "scikit-learn", "Pandas", "LangChain");

        addSkills(skills, SkillCategory.UI_UX,
                "Figma", "와이어프레임", "프로토타이핑", "사용성 테스트");

        addSkills(skills, SkillCategory.PLANNING,
                "요구사항 정의", "화면 설계서", "Notion", "Jira");

        // 3. 한 번에 DB에 저장한다
        skillRepository.saveAll(skills);
    }


    private void addSkills(List<Skill> skills, SkillCategory category, String... names) {
        for (String name : names) {
            skills.add(new Skill(name, category));
        }
    }
}