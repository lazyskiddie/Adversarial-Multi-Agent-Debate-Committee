package com.multi_Agent.debate;

import com.multi_Agent.debate.Models.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class DebateOrchestrator {
    private final ChatClient advocate, skeptic, extractor, judge;
    private final EventBus bus;
    private final FactChecker checker;
    private final CaseRepository repo;

    public DebateOrchestrator(@Qualifier("advocate") ChatClient advocate,
                              @Qualifier("skeptic") ChatClient skeptic,
                              @Qualifier("extractor") ChatClient extractor,
                              @Qualifier("judge") ChatClient judge,
                              EventBus bus, FactChecker checker, CaseRepository repo) {
        this.advocate = advocate;
        this.skeptic = skeptic;
        this.extractor = extractor;
        this.judge = judge;
        this.bus = bus;
        this.checker = checker;
        this.repo = repo;
    }

    //Runs the whole debate on a virtual thread, so the code below can be plain blocking code
    public void startAsync(String caseId) {
        Thread.startVirtualThread(() -> run(caseId));
    }

    private void run(String caseId) {
        try {
            Map<String, Object> c = repo.findCase(caseId).orElseThrow();
            String merchantId = (String) c.get("merchant_id");
            int rounds = ((Number) c.get("rounds")).intValue();

            String lastAdvocate = "", lastSkeptic = "";
            for (int r = 1; r <= rounds; r++) {
                bus.publish(caseId, new DebateEvent("ROUND_START", null, r, "Round " + r + " of " + rounds, null));
                lastAdvocate = turn("ADVOCATE", advocate, caseId, merchantId, r, rounds, lastSkeptic);
                lastSkeptic = turn("SKEPTIC", skeptic, caseId, merchantId, r, rounds, lastAdvocate);
            }
            judge(caseId);
        } catch (Exception e) {
            String detail = e.getMessage();
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t instanceof org.springframework.web.reactive.function.client.WebClientResponseException w) {
                    detail = w.getStatusCode() + " " + w.getResponseBodyAsString();
                    break;
                }
            }
            System.err.println("Debate failed: " + detail);
            repo.setStatus(caseId, Status.FAILED);
            bus.publish(caseId, new DebateEvent("ERROR", null, 0, "Debate failed: " + detail, null));
        }
    }

    private String turn(String agent, ChatClient client, String caseId, String merchantId,
                        int round, int rounds, String opponentLast) {
        String prompt = """
                Case: merchant onboarding review for merchantId=%s. This is round %d of %d.
                %s
                Gather evidence with the tools, then write your argument.
                """.formatted(merchantId, round, rounds,
                opponentLast.isBlank() ? "You open the debate; there is nothing to rebut yet."
                        : "Your opponent's last argument:\n" + opponentLast);

        StringBuilder sb = new StringBuilder();
        client.prompt().user(prompt)
                .toolContext(Map.of("caseId", caseId, "agent", agent, "round", round))
                .stream().content()
                .doOnNext(tok -> {
                    sb.append(tok);
                    bus.publish(caseId, new DebateEvent("TOKEN", agent, round, tok, null));
                })
                .blockLast();
        String text = sb.toString();
        bus.publish(caseId, new DebateEvent("ARGUMENT_DONE", agent, round, text, null));
        // Extract claims, then verify them deterministically.
        ClaimsOutput out = extractor.prompt().user("Argument by " + agent + ":\n" + text).call().entity(ClaimsOutput.class);
        if (out != null && out.claims() != null) {
            for (Claim claim : out.claims()) {
                VerifiedClaim v = checker.check(claim);
                repo.saveClaim(caseId, agent, round, v);
                bus.publish(caseId, new DebateEvent("FACT_CHECK", agent, round, claim.text(), v));
            }
        }
        return text;
    }
    private void judge(String caseId) {
        List<Map<String, Object>> args = repo.arguments(caseId);
        List<Map<String, Object>> claims = repo.claims(caseId);

        // Randomise who is "Side A" so position bias cannot favour one agent.
        boolean swap = ThreadLocalRandom.current().nextBoolean();
        String sideA = swap ? "SKEPTIC" : "ADVOCATE";
        String sideB = swap ? "ADVOCATE" : "SKEPTIC";

        String prompt = "Debate transcript and fact-check results.\n\n"
                + describeSide("Side A", sideA, args, claims)
                + describeSide("Side B", sideB, args, claims);

        JudgeOutput o = judge.prompt().user(prompt).call().entity(JudgeOutput.class);

        double advRatio = ratio("ADVOCATE", claims);
        double skpRatio = ratio("SKEPTIC", claims);
        int advLlm = swap ? o.sideBScore() : o.sideAScore();
        int skpLlm = swap ? o.sideAScore() : o.sideBScore();

        // Final score = 60% judge's qualitative score + 40% share of claims that survived fact-checking.
        int advScore = (int) Math.round(0.6 * advLlm + 0.4 * advRatio * 100);
        int skpScore = (int) Math.round(0.6 * skpLlm + 0.4 * skpRatio * 100);

        String rec = o.recommendation() == null ? "ESCALATE" : o.recommendation().toUpperCase(Locale.ROOT);
        if (o.confidence() < 0.6) rec = "ESCALATE";   // low confidence always goes to a human with extra care

        List<String> keyPoints = o.keyPoints() == null ? List.of()
                : o.keyPoints().stream().map(s -> unmask(s, sideA, sideB)).toList();
        Verdict v = new Verdict(advScore, skpScore, advRatio, skpRatio, rec, o.confidence(),
                keyPoints, unmask(o.rationale(), sideA, sideB));

        repo.saveVerdict(caseId, v);
        bus.publish(caseId, new DebateEvent("JUDGE_SCORE", "JUDGE", 0, v.rationale(), v));
        repo.setStatus(caseId, Status.AWAITING_HUMAN);
        bus.publish(caseId, new DebateEvent("AWAITING_HUMAN", null, 0, "Waiting for human decision", null));
    }
    private String describeSide(String label, String agent, List<Map<String, Object>> args, List<Map<String, Object>> claims) {
        StringBuilder sb = new StringBuilder("=== " + label + " ===\n");
        args.stream().filter(a -> agent.equals(a.get("agent")))
                .forEach(a -> sb.append("Round ").append(a.get("round_no")).append(": ").append(a.get("content")).append("\n"));
        sb.append("Fact-check results for ").append(label).append(":\n");
        claims.stream().filter(c -> agent.equals(c.get("agent")))
                .forEach(c -> sb.append("- [").append(c.get("status")).append("] ").append(c.get("claim_text")).append("\n"));
        return sb.append("\n").toString();
    }

    private double ratio(String agent, List<Map<String, Object>> claims) {
        long total = claims.stream().filter(c -> agent.equals(c.get("agent"))).count();
        long ok = claims.stream().filter(c -> agent.equals(c.get("agent")) && "VERIFIED".equals(c.get("status"))).count();
        return total == 0 ? 0.5 : (double) ok / total;
    }

    private String unmask(String s, String sideA, String sideB) {
        return s == null ? null : s.replace("Side A", sideA).replace("Side B", sideB);
    }
}