package com.kdt.taskflow.dto;

public record ChatResponse(
        String reply,
        String route,
        String routeLabel
) {
}
