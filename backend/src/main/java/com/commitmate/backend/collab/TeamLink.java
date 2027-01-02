package com.commitmate.backend.collab;

import com.commitmate.backend.common.BaseEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Objects;

/**
 * 협업 공간 링크 모음의 링크 한 개 (GitHub 저장소, Discord 채널 등). 팀원 누구나 추가·수정·삭제한다.
 *
 * <p>팀 모듈과 경계를 나누려고 Team 엔티티 대신 프로젝트 번호만 들고 있다 (팀은 프로젝트와 1:1).
 */
@Entity
@Table(name = "team_link", indexes = @Index(name = "idx_team_link_project", columnList = "project_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TeamLink extends BaseEntity {

    public static final int TITLE_MAX = 50;
    public static final int URL_MAX = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(nullable = false, length = TITLE_MAX)
    private String title;

    @Column(nullable = false, length = URL_MAX)
    private String url;

    /** null = 미분류 */
    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    public TeamLink(Long projectId, String title, String url, Long categoryId, Long createdBy) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.createdBy = Objects.requireNonNull(createdBy, "createdBy");
        edit(title, url, categoryId);
    }

    void edit(String title, String url, Long categoryId) {
        this.title = Objects.requireNonNull(title, "title");
        this.url = Objects.requireNonNull(url, "url");
        this.categoryId = categoryId;
    }

    void uncategorize() {
        this.categoryId = null;
    }
}
