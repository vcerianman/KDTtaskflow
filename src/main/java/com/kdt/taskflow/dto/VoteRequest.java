package com.kdt.taskflow.dto;

import jakarta.validation.constraints.NotNull;

public record VoteRequest(
        @NotNull(message = "Vote score is required")
        Integer voteType
) {
}
