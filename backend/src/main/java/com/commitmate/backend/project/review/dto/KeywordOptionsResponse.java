package com.commitmate.backend.project.review.dto;

import com.commitmate.backend.project.review.PraiseKeyword;
import com.commitmate.backend.project.review.RegretKeyword;

import java.util.Arrays;
import java.util.List;

/**
 * 평가 화면에 띄울 키워드 목록 (GET /api/reviews/keywords). 문구를 서버 한 곳에서 관리하려고 내려 준다.
 * group: 칭찬은 ATTITUDE(협업 태도) · SKILL(기술 역량)
 */
public record KeywordOptionsResponse(List<Praise> praises, List<Regret> regrets, int maxPerKind) {

    public record Praise(String code, String label, PraiseKeyword.Group group) {}

    public record Regret(String code, String label) {}

    public static KeywordOptionsResponse of(int maxPerKind) {
        return new KeywordOptionsResponse(
                Arrays.stream(PraiseKeyword.values()).map(p -> new Praise(p.name(), p.getLabel(), p.getGroup())).toList(),
                Arrays.stream(RegretKeyword.values()).map(r -> new Regret(r.name(), r.getLabel())).toList(),
                maxPerKind);
    }
}
