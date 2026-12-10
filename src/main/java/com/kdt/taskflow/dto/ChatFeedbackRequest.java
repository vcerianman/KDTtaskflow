package com.kdt.taskflow.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ChatFeedbackRequest(
        @Size(max = 500, message = "question max 500 characters")
        String question,

        @Size(max = 1000, message = "reply max 1000 characters")
        String reply,

        @NotNull(message = "helpful flag is required")
        Boolean helpful,

        @Size(max = 120, message = "currentPage max 120 characters")
        String currentPage
) {
}
