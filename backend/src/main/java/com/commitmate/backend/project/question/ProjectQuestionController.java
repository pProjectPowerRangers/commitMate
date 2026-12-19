package com.commitmate.backend.project.question;

import com.commitmate.backend.project.question.dto.AnswerRequest;
import com.commitmate.backend.project.question.dto.QuestionCreateRequest;
import com.commitmate.backend.project.question.dto.QuestionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "ProjectQuestion", description = "공고 지원 전 질문 (사용자 테스트 반영)")
@RestController
@RequestMapping("/api/projects/{projectId}/questions")
@RequiredArgsConstructor
public class ProjectQuestionController {

    private final ProjectQuestionService questionService;

    @Operation(summary = "질문 목록", description = "로그인 없이 볼 수 있다. 최근 질문이 위.")
    @GetMapping
    public List<QuestionResponse> list(@PathVariable Long projectId) {
        return questionService.list(projectId);
    }

    @Operation(summary = "질문 남기기", description = "로그인한 사람 누구나. 300자까지.")
    @PostMapping
    public ResponseEntity<QuestionResponse> ask(@PathVariable Long projectId,
                                                @Valid @RequestBody QuestionCreateRequest request,
                                                @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(questionService.ask(projectId, userId, request));
    }

    @Operation(summary = "답 달기", description = "팀장만. 이미 답이 있으면 바꾼다. 팀장이 아니면 403 PROJECT_019.")
    @PutMapping("/{questionId}/answer")
    public QuestionResponse answer(@PathVariable Long projectId, @PathVariable Long questionId,
                                   @Valid @RequestBody AnswerRequest request,
                                   @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return questionService.answer(projectId, questionId, userId, request);
    }
}
