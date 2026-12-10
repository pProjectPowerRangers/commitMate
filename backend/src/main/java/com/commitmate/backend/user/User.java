package com.commitmate.backend.user;

import com.commitmate.backend.common.BaseEntity;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import jakarta.persistence.*;
import lombok.Getter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 가입할 때는 이메일·비밀번호·이름만 받고, 나머지는 프로필 편집에서 채운다
@Entity
@Table(name = "users")
@Getter
public class User extends BaseEntity { // BaseEntity를 상속하면 created_at이 자동으로 채워진다

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String email;

    @Column(nullable = false)
    private String password;

    @Column(nullable = false, length = 30)
    private String name;

    // 아래는 프로필 편집에서 채우는 값 (가입 직후에는 비어 있음)

    @Column(length = 50) // 학과
    private String major;

    private Integer grade; // 학년 (비어 있을 수 있어서 int가 아니라 Integer)

    @Column(length = 200) // 한 줄 소개
    private String intro;

    @Column(length = 200) // GitHub 주소
    private String githubUrl;

    @Enumerated(EnumType.STRING) // DB에 숫자가 아니라 "BACKEND"처럼 이름으로 저장
    @Column(length = 20)
    private SkillCategory preferredRole; // 희망 역할

    private Integer weeklyHours; // 주당 가능 시간 1~40 (가입 직후엔 비어 있음)

    // 선호 시간대 여러 개 → user_time_slot 이라는 별도 표에 저장
    @ElementCollection
    @CollectionTable(name = "user_time_slot", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "time_slot", length = 20)
    private Set<TimeSlot> timeSlots = new HashSet<>();

    // 관심 분야 여러 개 → user_interest 라는 별도 표에 저장
    @ElementCollection
    @CollectionTable(name = "user_interest", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "interest", length = 20)
    private Set<ProjectField> interests = new HashSet<>();

    // 보유 기술 목록. User를 저장하면 UserSkill도 같이 저장된다(cascade)
    // 목록에서 빼면 DB에서도 지워진다(orphanRemoval)
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<UserSkill> skills = new ArrayList<>();

    protected User() {
    }

    public User(String email, String password, String name) {
        this.email = email; // 이메일
        this.password = password; // 암호화된 비밀번호
        this.name = name; // 이름
    }

    public void addSkill(Skill skill, int level) {
        for (UserSkill existing : skills) {
            if (existing.getSkill() == skill) {
                throw new UserException(UserErrorCode.DUPLICATE_SKILL);
            }
        }
        skills.add(new UserSkill(this, skill, level));
    }

    // 프로필 완성 여부: 매칭 점수 계산에 꼭 필요한 3가지가 다 있으면 true
    public boolean isProfileComplete() {
        return !skills.isEmpty() // 기술이 1개 이상 있고
                && weeklyHours != null // 주당 가능 시간이 입력돼 있고
                && !timeSlots.isEmpty(); // 시간대가 1개 이상 있으면 완성
    }
}