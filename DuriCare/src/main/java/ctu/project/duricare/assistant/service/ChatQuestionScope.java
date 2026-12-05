package ctu.project.duricare.assistant.service;

import org.springframework.ai.chat.model.ChatResponse;

/** Closed internal labels, never model-generated user-facing text. */
public enum ChatQuestionScope {
    IN_SCOPE(null), OUT_OF_SCOPE_VI(
            "Mình hỗ trợ chăm sóc vườn sầu riêng và sử dụng DuriCare. Câu hỏi này nằm ngoài phạm vi hỗ trợ của mình."), OUT_OF_SCOPE_EN(
                    "I help with durian garden care and using DuriCare. This question is outside my support scope."), CLARIFY_VI(
                            "Bạn muốn hỏi nội dung nào về vườn sầu riêng hoặc cách sử dụng DuriCare? Bạn hãy nêu rõ để mình hỗ trợ đúng."), CLARIFY_EN(
                                    "What would you like to know about your durian garden or using DuriCare? Please clarify your question."), MIXED_VI(
                                            "Mình hỗ trợ phần chăm sóc vườn sầu riêng và sử dụng DuriCare. Bạn hãy tách riêng phần câu hỏi đó để mình kiểm tra."), MIXED_EN(
                                                    "I can help with the durian garden or DuriCare part. Please ask that part separately so I can check it."), SOCIAL_VI(
                                                            "Chào bạn! Mình có thể hỗ trợ chăm sóc vườn sầu riêng và hướng dẫn sử dụng DuriCare."), SOCIAL_EN(
                                                                    "Hello! I can help with durian garden care and using DuriCare.");

    public static final String CONTEXT_KEY = "duricare.scopeClassification";
    public enum Classification {
        INSTANCE
    }
    public static final String UNAVAILABLE = "Mình chưa xác định được phạm vi câu hỏi. Bạn hãy hỏi rõ nội dung về vườn sầu riêng hoặc DuriCare."
            + " / Please clarify your question about durian garden care or DuriCare.";
    private final String reply;
    ChatQuestionScope(String reply) {
        this.reply = reply;
    }
    public String reply() {
        return reply;
    }

    public static ChatQuestionScope parse(ChatResponse response) {
        if (response == null || response.getResults().size() != 1 || response.getResult().getOutput() == null) {
            throw new InvalidResponse();
        }
        var output = response.getResult().getOutput();
        if (output.getToolCalls() != null && !output.getToolCalls().isEmpty()) {
            throw new InvalidResponse();
        }
        var text = output.getText();
        if (text == null || text.length() > 64) {
            throw new InvalidResponse();
        }
        try {
            return valueOf(text.strip());
        } catch (IllegalArgumentException invalid) {
            throw new InvalidResponse();
        }
    }

    public static final class InvalidResponse extends RuntimeException {
        public InvalidResponse() {
            super("CHAT_SCOPE_INVALID_RESPONSE");
        }
    }
}
