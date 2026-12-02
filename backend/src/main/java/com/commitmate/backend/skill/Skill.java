package com.commitmate.backend.skill;

import jakarta.persistence.*;   // JPA 도구 (@Entity, @Id, @Column 등)
import lombok.Getter;           // getter를 자동으로 만들어 주는 도구


@Entity
@Table(name = "skill")
@Getter
public class Skill {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SkillCategory category;


    protected Skill() {
    }

    public Skill(String name, SkillCategory category) {
        this.name = name;
        this.category = category;
    }
}