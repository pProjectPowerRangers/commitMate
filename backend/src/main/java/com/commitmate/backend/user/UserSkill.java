package com.commitmate.backend.user;

import com.commitmate.backend.skill.Skill;
import jakarta.persistence.*;
import lombok.Getter;


@Entity
@Table(
        name = "user_skill",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "skill_id"}))
@Getter
public class UserSkill {

    public static final int MIN_LEVEL = 1;
    public static final int MAX_LEVEL = 4;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 여러 UserSkill이 한 User에 속함 (N:1)
    // LAZY: user 정보가 실제로 필요할 때만 DB에서 꺼냄
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "skill_id", nullable = false)
    private Skill skill;

    @Column(nullable = false)
    private int level;

    protected UserSkill() {
    }

    // User.addSkill()에서만 부르도록 public을 붙이지 않음 -> 같은 패키지에서만 사용 가능
    UserSkill(User user, Skill skill, int level) {
        checkLevel(level);
        this.user = user;
        this.skill = skill;
        this.level = level;
    }

    void changeLevel(int level){
        checkLevel(level);
        this.level = level;
    }

    private static void checkLevel(int level){
        if (level < MIN_LEVEL || level > MAX_LEVEL){
            throw new IllegalArgumentException("레벨은 1~4만 가능합니다: " + level);
        }
    }
}