package com.multi_Agent.debate;

import java.util.List;

public final class Models {
    private Models() {}

    public enum Status {
        CREATED,
        DEBATING,
        AWAITING_HUMAN,
        APPROVED,
        REJECTED,
        FAILED
    }

    // Everything the browser sees. type: ROUND_START, TOOL_CALL, TOKEN, ARGUMENT_DONE, FACT_CHECK, JUDGE_SCORE, AWAITING_HUMAN, FINAL, ERROR
    public record DebateEvent(String type, String agent, int round, String content, Object data) {}

    // A checkable claim extracted from an argument. type: NUMBER | POLICY | OTHER
    public record Claim(String text, String type, String sourceId, String field, String statedValue) {}
    public record ClaimsOutput(List<Claim> claims) {}
    // status: VERIFIED | FALSE | UNVERIFIED
    public record VerifiedClaim(Claim claim, String status, String actualValue) {}

    // What the Judge LLM returns (sides are anonymised and shuffled)
    public record JudgeOutput(int sideAScore, int sideBScore, String recommendation,
                              double confidence, List<String> keyPoints, String rationale) {}

    // What the humans see: LLM judgement blended with deterministic fact ratios
    public record Verdict(int advocateScore, int skepticScore,
                          double advocateFactRatio, double skepticFactRatio,
                          String recommendation, double confidence,
                          List<String> keyPoints, String rationale) {}

    public record CreateCase(String merchantId, Integer rounds) {}
    public record Decision(String decision, String note, String decidedBy) {}
}
