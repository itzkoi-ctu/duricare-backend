package ctu.project.duricare.assistant.service;

/** Trusted request-local dispatch budget, shared by both chat providers. */
public final class ChatRoundBudget {
    public static final String CONTEXT_KEY = "duricare.chatRoundBudget";
    public static final int MAX_ROUNDS = 8;
    public static final String REFUSAL = "Tôi chưa hoàn tất việc kiểm tra dữ liệu trong giới hạn của lượt chat này. "
            + "Bạn hãy hỏi riêng một khu vực hoặc một nội dung để tôi kiểm tra lại.";
    private int rounds;

    public synchronized void beforeModel() {
        if (rounds >= MAX_ROUNDS) {
            throw new Exhausted();
        }
        rounds++;
    }

    public static final class Exhausted extends RuntimeException {
        public Exhausted() {
            super("Chat model-round budget exhausted");
        }
    }
}
