package com.project.bluemoon.chatbot.service;

import com.project.bluemoon.chatbot.dto.request.ChatAskRequest;
import com.project.bluemoon.chatbot.dto.request.ChatHistoryItem;
import com.project.bluemoon.chatbot.dto.request.ChatRole;
import com.project.bluemoon.chatbot.dto.response.ChatAskResponse;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ChatbotService {

    private final CurrentAccount currentAccount;
    private final ChatbotProperties properties;
    private final ChatbotRulesLoader rulesLoader;
    private final ChatbotRateLimiter rateLimiter;
    private final ChatInputSanitizer inputSanitizer;
    private final GeminiClient geminiClient;
    private final Clock clock;

    public ChatbotService(
            CurrentAccount currentAccount,
            ChatbotProperties properties,
            ChatbotRulesLoader rulesLoader,
            ChatbotRateLimiter rateLimiter,
            ChatInputSanitizer inputSanitizer,
            GeminiClient geminiClient,
            Clock clock) {
        this.currentAccount = currentAccount;
        this.properties = properties;
        this.rulesLoader = rulesLoader;
        this.rateLimiter = rateLimiter;
        this.inputSanitizer = inputSanitizer;
        this.geminiClient = geminiClient;
        this.clock = clock;
    }

    /**
     * Không đặt @Transactional vì phương thức gọi HTTP ngoài tới Gemini API.
     */
    public ChatAskResponse ask(ChatAskRequest request) {
        long accountId = currentAccount.requireActive();

        if (!properties.hasApiKey()) {
            throw new BusinessException(
                    ChatbotErrors.CHAT_SERVICE_NOT_CONFIGURED,
                    "Chatbot API key is not configured");
        }

        rateLimiter.checkAndRecord(accountId);

        String sanitizedMessage = inputSanitizer.sanitize(request.message().trim());
        List<ChatHistoryItem> sanitizedHistory = request.history() == null
                ? List.of()
                : request.history().stream()
                        .map(item -> new ChatHistoryItem(item.role(), inputSanitizer.sanitize(item.content().trim())))
                        .toList();
        validateHistory(sanitizedHistory);

        String systemInstruction = rulesLoader.loadSystemInstruction();
        String answer = geminiClient.generateAnswer(systemInstruction, sanitizedHistory, sanitizedMessage);

        return new ChatAskResponse(answer, properties.getModel(), Instant.now(clock));
    }

    /**
     * Kiểm tra lịch sử bắt đầu bằng lượt USER và luân phiên USER/ASSISTANT để hạn chế spoof multi-turn.
     */
    private static void validateHistory(List<ChatHistoryItem> history) {
        if (history.isEmpty()) {
            return;
        }
        if (history.getFirst().role() != ChatRole.USER) {
            throw new BusinessException("INVALID_CHAT_HISTORY", "Chat history must start with a USER message");
        }
        for (int i = 1; i < history.size(); i++) {
            if (history.get(i).role() == history.get(i - 1).role()) {
                throw new BusinessException("INVALID_CHAT_HISTORY", "Chat history roles must alternate");
            }
        }
    }
}
