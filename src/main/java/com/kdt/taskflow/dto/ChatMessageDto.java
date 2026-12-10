package com.kdt.taskflow.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

public record ChatMessageDto(
        String role,

        @JsonAlias({"text", "message"})
        String content
) {
}
