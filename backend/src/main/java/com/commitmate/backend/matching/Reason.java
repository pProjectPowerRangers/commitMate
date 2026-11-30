package com.commitmate.backend.matching;

import java.util.List;

/**
 * 추천 이유 1개. 종류(type) + 관련 기술 이름(skills).
 *
 * <p>화면 문구는 {@link #label()}이 만든다. 회의에서 "문장 vs 태그"가 아직 안 정해져서
 * 짧은 태그형으로 두고, 프론트가 type으로 아이콘·색을 고를 수 있게 type도 같이 내려준다.
 * 조사(을/를)는 영어 기술 이름에 맞추기 어려워서 쓰지 않는다.
 *
 * <p>예: REQUIRED_FILLED [React] → "필수 기술 충족: React"
 */
public record Reason(Type type, List<String> skills) {

    public enum Type {
        /** 팀이 부족한 필수 기술을 요구 레벨 이상으로 채움 */
        REQUIRED_FILLED("필수 기술 충족"),
        /** 팀이 부족한 필수 기술 레벨을 올리지만 요구 레벨엔 못 미침 */
        REQUIRED_RAISED("필수 기술 보강"),
        /** 팀이 부족한 우대 기술을 요구 레벨 이상으로 채움 */
        PREFERRED_FILLED("우대 기술 충족"),
        /** 팀이 부족한 우대 기술 레벨을 올림 (요구 레벨 미만) */
        PREFERRED_RAISED("우대 기술 보강"),
        /** 주당 가능 시간이 프로젝트 기대 시간 이상이고 시간대도 하나 이상 겹침 */
        TIME_FIT("가능 시간·시간대 맞음"),
        /** 관심 분야가 프로젝트 분야와 같음 */
        INTEREST_MATCH("관심 분야 일치");

        private final String text;
        Type(String text) { this.text = text; }
        public String text() { return text; }
    }

    public Reason {
        skills = skills == null ? List.of() : List.copyOf(skills);
    }

    /** 화면 표시 문구. 기술이 있으면 "필수 기술 충족: React·Docker" */
    public String label() {
        return skills.isEmpty() ? type.text : type.text + ": " + String.join("·", skills);
    }
}
