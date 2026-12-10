package com.kdt.taskflow.service;

import com.kdt.taskflow.dto.ChatConfigResponse;
import com.kdt.taskflow.dto.ChatFeedbackRequest;
import com.kdt.taskflow.dto.ChatRequest;
import com.kdt.taskflow.dto.ChatResponse;

public interface ChatService {

    ChatResponse chat(ChatRequest request, String currentUsername);

    void recordFeedback(ChatFeedbackRequest request, String currentUsername);

    ChatConfigResponse getConfig(String page, String currentUsername);
}
