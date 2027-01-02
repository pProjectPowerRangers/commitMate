package com.commitmate.backend.collab;

import com.commitmate.backend.common.BaseEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Objects;

/** 링크 모음의 카테고리. 팀이 이름을 직접 정한다. 카테고리를 안 고른 링크는 "미분류" (TeamLink.categoryId = null) */
@Entity
@Table(name = "team_link_category", uniqueConstraints = @UniqueConstraint(
        name = "uk_team_link_category_project_name", columnNames = {"project_id", "name"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LinkCategory extends BaseEntity {

    public static final int NAME_MAX = 20;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(nullable = false, length = NAME_MAX)
    private String name;

    public LinkCategory(Long projectId, String name) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.name = Objects.requireNonNull(name, "name");
    }

    void rename(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }
}
