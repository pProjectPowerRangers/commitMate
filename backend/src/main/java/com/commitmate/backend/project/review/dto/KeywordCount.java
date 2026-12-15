package com.commitmate.backend.project.review.dto;

/**
 * 키워드 하나와 받은 횟수. code = enum 이름(FINISHES_TASKS), label = 화면 문구("맡은 일을 끝까지 해요")
 */
public record KeywordCount(String code, String label, long count) {
}
