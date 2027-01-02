package com.commitmate.backend.collab.dto;

import com.commitmate.backend.collab.LinkCategory;

public record LinkCategoryResponse(Long id, String name) {

    public static LinkCategoryResponse from(LinkCategory category) {
        return new LinkCategoryResponse(category.getId(), category.getName());
    }
}
