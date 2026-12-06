package com.commitmate.backend.common;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/**
 * 목록 API 공통 페이지 응답.
 *
 * <p>Spring Data의 Page를 그대로 JSON으로 내보내면 내부 구조가 바뀔 수 있다는 경고가 나오고 필드도 많다.
 * 프론트가 쓰는 값만 고정된 모양으로 내보낸다. page는 0부터 시작한다.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext
) {
    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.hasNext()
        );
    }
}
