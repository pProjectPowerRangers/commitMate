package com.commitmate.backend.collab.dto;

import com.commitmate.backend.collab.TeamLink;

/** categoryId가 null이면 미분류 */
public record LinkResponse(Long id, String title, String url, Long categoryId, Long createdBy) {

    public static LinkResponse from(TeamLink link) {
        return new LinkResponse(link.getId(), link.getTitle(), link.getUrl(), link.getCategoryId(), link.getCreatedBy());
    }
}
