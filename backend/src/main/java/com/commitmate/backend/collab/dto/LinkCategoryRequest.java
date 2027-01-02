package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 링크 카테고리 만들기·이름 바꾸기 */
public record LinkCategoryRequest(@NotBlank @Size(max = 20) String name) {
}
