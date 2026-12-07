package com.commitmate.backend.matching;

import java.util.List;

/**
 * 추천 이유 1개 (지원자 <b>상세</b> 화면 전용, 목록 카드는 {@link ApplicantInsight.Summary} 태그를 쓴다).
 * 종류(type) + 관련 기술 이름(skills). 화면 문장은 {@link #sentence()}가 만든다.
 *
 * <p>조사(을/를)는 영어 기술 이름에 맞추기 어려워서 기술 이름은 문장 끝 콜론 뒤에 붙인다.
 * <br>예: REQUIRED_FILLED [React] → "팀에 부족한 필수 기술을 채워요: React"
 * <p>나중에 Bedrock 추천 이유로 바꿀 자리 (명세 reasons[]).
 */
public record Reason(Type type, List<String> skills) {

    /** 선언 순서 = 상세 화면에 보여줄 순서(중요한 순) */
    public enum Type {
        /** 팀이 부족한 필수 기술을 요구 레벨 이상으로 채움 */
        REQUIRED_FILLED("팀에 부족한 필수 기술을 채워요"),
        /** 팀이 부족한 필수 기술 레벨을 올리지만 요구 레벨엔 못 미침 */
        REQUIRED_RAISED("필수 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요)"),
        /** 팀이 부족한 우대 기술을 요구 레벨 이상으로 채움 */
        PREFERRED_FILLED("팀에 부족한 우대 기술을 채워요"),
        /** 팀이 부족한 우대 기술 레벨을 올림 (요구 레벨 미만) */
        PREFERRED_RAISED("우대 기술 레벨을 올려 줘요(요구 레벨엔 못 미쳐요)"),
        /** 주당 가능 시간이 프로젝트 기대 시간 이상이고 시간대도 하나 이상 겹침 */
        TIME_FIT("가능 시간과 시간대가 프로젝트와 맞아요"),
        /** 관심 분야가 프로젝트 분야와 하나 이상 겹침 (프로젝트 분야는 1~3개) */
        INTEREST_MATCH("관심 분야가 프로젝트와 겹쳐요");

        private final String text;
        Type(String text) { this.text = text; }
        public String text() { return text; }
    }

    public Reason {
        skills = skills == null ? List.of() : List.copyOf(skills);
    }

    /** 화면 문장. 기술이 있으면 "팀에 부족한 필수 기술을 채워요: React·Docker" */
    public String sentence() {
        return skills.isEmpty() ? type.text : type.text + ": " + String.join("·", skills);
    }
}
