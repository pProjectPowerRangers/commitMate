package com.commitmate.backend.project.review;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 칭찬 키워드 (상세 설계 4장). 평가 1건에 최대 3개, 키워드 1개당 온도 +0.1.
 * 프로필에는 키워드별로 받은 횟수를 공개한다.
 */
@Getter
@RequiredArgsConstructor
public enum PraiseKeyword {

    // 협업 태도
    FINISHES_TASKS(Group.ATTITUDE, "맡은 일을 끝까지 해요"),
    ON_TIME(Group.ATTITUDE, "약속 시간을 잘 지켜요"),
    QUICK_REPLY(Group.ATTITUDE, "연락이 빨라요"),
    CAREFUL_CODE_REVIEW(Group.ATTITUDE, "코드 리뷰를 꼼꼼히 해줘요"),
    GOOD_MOOD(Group.ATTITUDE, "팀 분위기를 좋게 만들어요"),

    // 기술 역량
    GOOD_IDEAS(Group.SKILL, "아이디어가 좋아요"),
    PROBLEM_SOLVER(Group.SKILL, "문제를 끝까지 파고들어 해결해요"),
    CLEAN_CODE(Group.SKILL, "코드가 깔끔하고 읽기 쉬워요"),
    FAST_LEARNER(Group.SKILL, "새로운 기술을 빨리 익혀요"),
    GOOD_DOCS(Group.SKILL, "설명·문서화를 잘해요");

    /** 평가 화면에서 묶어 보여 줄 분류 */
    public enum Group { ATTITUDE, SKILL }

    private final Group group;
    private final String label;
}
