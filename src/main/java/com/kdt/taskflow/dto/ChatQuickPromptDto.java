package com.kdt.taskflow.dto;

public record ChatQuickPromptDto(
        String question,
        String reply,
        String route,
        String routeLabel
) {
}
