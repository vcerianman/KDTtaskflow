package com.kdt.taskflow.controller;

import com.kdt.taskflow.dto.ChatConfigResponse;
import com.kdt.taskflow.dto.ChatFeedbackRequest;
import com.kdt.taskflow.dto.ChatRequest;
import com.kdt.taskflow.dto.ChatResponse;
import com.kdt.taskflow.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    /**
     * POST /api/chat — Core AI guide and navigation query endpoint.
     */
    @PostMapping
    public ResponseEntity<ChatResponse> chat(
            @Valid @RequestBody ChatRequest request,
            @AuthenticationPrincipal String currentUsername) {
        return ResponseEntity.ok(chatService.chat(request, currentUsername));
    }

    /**
     * POST /api/chat/feedback — Log user thumbs-up/thumbs-down feedback for bot responses.
     */
    @PostMapping("/feedback")
    public ResponseEntity<Map<String, Object>> feedback(
            @Valid @RequestBody ChatFeedbackRequest request,
            @AuthenticationPrincipal String currentUsername) {
        chatService.recordFeedback(request, currentUsername);
        return ResponseEntity.ok(Map.of("status", "ok", "recorded", true));
    }

    /**
     * GET /api/chat/config — Context-aware quick prompts, greeting, and availability.
     */
    @GetMapping("/config")
    public ResponseEntity<ChatConfigResponse> config(
            @RequestParam(required = false, defaultValue = "/") String page,
            @AuthenticationPrincipal String currentUsername) {
        return ResponseEntity.ok(chatService.getConfig(page, currentUsername));
    }
}
