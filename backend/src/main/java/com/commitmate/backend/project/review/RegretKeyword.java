package com.commitmate.backend.project.review;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 아쉬움 키워드 (상세 설계 4장). 평가 1건에 최대 3개, 키워드 1개당 온도 −0.2.
 * 공개하지 않는다: 온도에만 반영하고, 받은 횟수는 본인에게만 보여 준다(누가 줬는지는 비공개).
 */
@Getter
@RequiredArgsConstructor
public enum RegretKeyword {

    SLOW_REPLY("연락이 잘 안 돼요"),
    MISSES_DEADLINES("마감을 자주 놓쳐요"),
    DROPPED_TASKS("맡은 일을 중간에 놓았어요"),
    LATE("약속 시간을 자주 어겨요"),
    LOW_PARTICIPATION("회의·작업 참여가 적어요"),
    DOES_NOT_SHARE("작업 내용을 공유하지 않아요"),
    PUSHES_OPINIONS("의견을 일방적으로 밀어붙여요"),
    IGNORES_FEEDBACK("피드백을 잘 받아들이지 않아요");

    private final String label;
}
