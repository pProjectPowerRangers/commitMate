package com.commitmate.backend.collab.dto;

import com.commitmate.backend.collab.TeamLink;

public record LinkResponse(Long id, String title, String url, Long createdBy) {

    public static LinkResponse from(TeamLink link) {
        return new LinkResponse(link.getId(), link.getTitle(), link.getUrl(), link.getCreatedBy());
    }
}
