package com.kdt.taskflow.dto;

import java.util.List;

public record ChatConfigResponse(
        boolean enabled,
        String greeting,
        List<ChatQuickPromptDto> quickPrompts
) {
}
