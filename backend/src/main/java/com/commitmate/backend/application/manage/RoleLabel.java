package com.commitmate.backend.application.manage;

import com.commitmate.backend.skill.SkillCategory;

/**
 * 역할 enum → 화면에 보여 줄 한국어 이름. 명세(applicants.md, balance.md)의 role.name, 제안 문구에 쓴다.
 * 새 카테고리가 생기면 switch가 컴파일 에러를 내서 빠뜨릴 수 없다 (default 없음).
 *
 * <p>public인 이유 (C-8): 알림 이벤트(application.event)의 roleLabel도 이 표로 채운다.
 * 같은 패키지 밖(ApplicationEvents)에서 부르므로 package-private이면 컴파일이 안 된다.
 */
public final class RoleLabel {

    private RoleLabel() {}

    public static String of(SkillCategory role) {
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
