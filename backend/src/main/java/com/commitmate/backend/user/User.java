package com.commitmate.backend.user;

import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import jakarta.persistence.*;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


// 가입할 때는 이메일·비밀번호·이름만 받고, 나머지는 프로필 편집(A-3)에서 채울 예정

@Entity
@Table(name = "users")
@Getter
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)   // 같은 이메일로 두 번 가입 불가
    private String email;

    @Column(nullable = false)   // BCrypt로 암호화된 비밀번호 (원래 비밀번호는 저장하지 않음)
    private String password;

    @Column(nullable = false, length = 30)
    private String name;

    // 아래는 프로필 편집에서 채우는 값 (가입 직후에는 비어 있음)

    @Column(length = 50)
    private String major;

    private Integer grade;

    @Column(length = 200)
    private String intro;

    @Column(length = 200)
    private String githubUrl;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private SkillCategory preferredRole;   // 희망 역할

    private Integer weeklyHours;           // 주당 가능 시간 1~40

    // 선호 시간대 여러 개 → user_time_slot 이라는 별도 표에 저장
    @ElementCollection
    @CollectionTable(name = "user_time_slot", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "time_slot", length = 20)
    private Set<TimeSlot> timeSlots = new HashSet<>();

    // TODO(A-3 프로필 PR): 관심 분야 Set<ProjectField> interests 추가 (#55 병합 후)

    // 보유 기술 목록. User를 저장하면 UserSkill도 같이 저장된다(cascade)
    // 목록에서 빼면 DB에서도 지워진다(orphanRemoval)
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<UserSkill> skills = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // JPA용 빈 생성자
    protected User() {
    }

    // 회원가입할 때 쓰는 생성자
    public User(String email, String password, String name) {
        this.email = email;
        this.password = password;
        this.name = name;
        this.createdAt = LocalDateTime.now();
    }

    //보유 기술 하나 추가. 레벨 검사는 UserSkill이
    public void addSkill(Skill skill, int level) {
        skills.add(new UserSkill(this, skill, level));
    }
}