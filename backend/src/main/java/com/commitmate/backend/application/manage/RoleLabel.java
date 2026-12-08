package com.commitmate.backend.application.manage;

import com.commitmate.backend.skill.SkillCategory;

/**
 * 역할 enum → 화면에 보여 줄 한국어 이름. 명세(applicants.md, balance.md)의 role.name, 제안 문구에 쓴다.
 * 새 카테고리가 생기면 switch가 컴파일 에러를 내서 빠뜨릴 수 없다 (default 없음).
 */
final class RoleLabel {

    private RoleLabel() {}

    static String of(SkillCategory role) {
        return switch (role) {
            case BACKEND -> "백엔드";
            case FRONTEND -> "프론트엔드";
            case DEVOPS -> "DevOps";
            case AI_DATA -> "AI·데이터";
            case UI_UX -> "UI/UX";
            case PLANNING -> "기획";
        };
    }
}
