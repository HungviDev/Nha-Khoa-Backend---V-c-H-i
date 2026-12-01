package com.medical.management.chat.service;

import com.medical.management.chat.dto.ChatRequest;
import com.medical.management.chat.dto.ChatResponse;

public interface ChatService {

    ChatResponse chat(Long userId, String userFullname, ChatRequest request);
}

