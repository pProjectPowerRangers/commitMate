package com.commitmate.backend.ai.draft;

import java.util.List;
import java.util.Optional;

/** 소개 글 → 공고 초안. 구현은 Gemini 하나와 "꺼짐" 하나. */
public interface ProjectDrafter {

    /** 꺼져 있으면 화면이 버튼을 숨긴다 */
    boolean enabled();

    /**
     * @param description 팀장이 쓴 소개 글
     * @param skillNames  고를 수 있는 기술 이름 전부 (DB의 기술 목록)
     * @return AI가 만든 그대로의 초안. 실패하면 빈 값
     */
    Optional<RawDraft> draft(String description, List<String> skillNames);
}
