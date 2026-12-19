package com.multi_Agent.debate;

import com.example.debate.Models.*;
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
            repo.setStatus(caseId, Status.FAILED);
            bus.publish(caseId, new DebateEvent("ERROR", null, 0, "Debate failed: " + e.getMessage(), null));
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
}