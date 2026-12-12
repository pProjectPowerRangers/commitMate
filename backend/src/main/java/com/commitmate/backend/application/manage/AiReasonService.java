package com.commitmate.backend.application.manage;

import com.commitmate.backend.ai.ReasonEvidence;
import com.commitmate.backend.ai.ReasonNarrator;
import com.commitmate.backend.application.manage.dto.AiReasonResponse;
import com.commitmate.backend.application.manage.dto.ApplicantDetailResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 지원자 상세의 "AI 한 줄 설명" (F5).
 *
 * <p>일부러 @Transactional을 붙이지 않았다.
 * 상세 계산(applicantQueryService.detail)은 자기 트랜잭션 안에서 끝나고 DB 연결을 돌려준 뒤,
 * 그다음에 Bedrock을 부른다. AI 응답을 기다리는 몇 초 동안 DB 연결을 붙잡고 있지 않기 위해서.
 *
 * <p>팀장 검사·없는 지원서 404는 detail()이 그대로 해 준다 (같은 규칙 재사용).
 */
@Service
@RequiredArgsConstructor
public class AiReasonService {

    private final ApplicantQueryService applicantQueryService;
    private final ReasonNarrator narrator;

    public AiReasonResponse aiReason(Long leaderId, Long projectId, Long applicationId) {
        ApplicantDetailResponse detail = applicantQueryService.detail(leaderId, projectId, applicationId);

        // 검토 중(PENDING)이 아니면 "합류하면"을 계산하지 않으므로(coverage == null) 설명할 근거도 없다
        if (detail.coverage() == null) return AiReasonResponse.none();

        ReasonEvidence evidence = new ReasonEvidence(
                detail.role().name(),
                detail.contribution(),
                detail.coverage().before(),
                detail.coverage().after(),
                detail.matchScore(),
                detail.skills().stream()
                        .map(s -> new ReasonEvidence.SkillLine(
                                s.name(), "REQUIRED".equals(s.importance()), s.requiredLevel(),
                                s.applicantLevel(), s.teamMaxLevel(),
                                s.effect() == null ? null : s.effect().name()))
                        .toList(),
                detail.reasons());

        return narrator.narrate(evidence)
                .map(AiReasonResponse::of)
                .orElseGet(AiReasonResponse::none);
    }
}
