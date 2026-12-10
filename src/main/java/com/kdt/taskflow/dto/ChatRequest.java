package com.kdt.taskflow.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record ChatRequest(
        @NotEmpty(message = "messages cannot be empty")
        List<ChatMessageDto> messages,

        String currentPage,

        String userRole
) {
}
