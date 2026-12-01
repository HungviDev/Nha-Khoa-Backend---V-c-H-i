package com.medical.management.chat.controller;

import com.medical.management.chat.dto.ChatRequest;
import com.medical.management.chat.dto.ChatResponse;
import com.medical.management.chat.service.ChatService;
import com.medical.management.common.response.ApiResponse;
import com.medical.management.security.service.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
@Tag(name = "AI Chatbox", description = "Patient AI Assistant APIs powered by Gemini")
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    @PreAuthorize("hasRole('PATIENT')")
    @Operation(summary = "Ask AI Dental Assistant (PATIENT role only)")
    public ResponseEntity<ApiResponse<ChatResponse>> chat(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChatRequest request) {

        ChatResponse response = chatService.chat(principal.getId(), principal.getFullname(), request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}

