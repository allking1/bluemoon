package com.project.bluemoon.chatbot.controller;

import com.project.bluemoon.chatbot.dto.request.ChatAskRequest;
import com.project.bluemoon.chatbot.dto.response.ChatAskResponse;
import com.project.bluemoon.chatbot.service.ChatbotService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chatbot")
public class ChatbotController {

    private final ChatbotService chatbotService;

    public ChatbotController(ChatbotService chatbotService) {
        this.chatbotService = chatbotService;
    }

    @PostMapping("/ask")
    public ResponseEntity<ChatAskResponse> ask(@Valid @RequestBody ChatAskRequest request) {
        return ResponseEntity.ok(chatbotService.ask(request));
    }
}
