package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.ai.GeminiClient;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 도우미가 쓰는 AI. 구현은 Gemini 하나와 "꺼짐" 하나 ({@link AssistantConfig}). 테스트에서는 정해 둔 답을 주는 가짜로 바꾼다. */
public interface AssistantModel {

    /** 꺼져 있으면 화면이 질문 칸을 숨긴다 */
    boolean enabled();

    /** @param allowTools false면 도구를 더 못 부르고 글로만 답한다 */
    Optional<GeminiClient.Turn> next(String system, List<Map<String, Object>> contents,
                                     List<Map<String, Object>> tools, boolean allowTools);
}
