package com.multi_Agent.debate;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AgentConfig {

    private static final String DEBATER_RULES = """
        Rules:
        - ALWAYS call the tools first (getMerchantProfile, listPolicies) and use only values the tools return.
        - Quote numbers exactly as returned. Never invent data or policy text.
        - Cite every factual statement, e.g. [merchant:M1001.chargeback_rate] or [POL-1.1].
        - From round 2 onwards, rebut the opponent's specific points.
        - Max 150 words. Plain text, no markdown headers.
        """;

    @Bean
    ChatClient advocate(ChatClient.Builder b, EvidenceTools tools) {
        return b.defaultSystem("""
            You are the ADVOCATE on a merchant-onboarding review committee.
            Build the strongest honest case FOR approving the merchant.
            """ + DEBATER_RULES).defaultTools(tools).build();
    }

    @Bean
    ChatClient skeptic(ChatClient.Builder b, EvidenceTools tools) {
        return b.defaultSystem("""
            You are the SKEPTIC (red team) on a merchant-onboarding review committee.
            Hunt for contradictions, anomalies and policy violations; argue AGAINST approval.
            """ + DEBATER_RULES).defaultTools(tools).build();
    }

    @Bean
    ChatClient extractor(ChatClient.Builder b) {
        return b.defaultSystem("""
            Extract verifiable claims from the argument. Return JSON only, no commentary.
            - Numeric claim about merchant data: type=NUMBER, sourceId="merchant:<id>", field=exact field name
              (e.g. chargeback_rate), statedValue=the number as stated.
            - Claim about a policy: type=POLICY, sourceId=policy code (e.g. POL-1.1), field="",
              statedValue=the key threshold or phrase attributed to that policy (e.g. "1.0%").
            - Any other checkable statement: type=OTHER, sourceId="", field="", statedValue="".
            text = the claim as written in the argument.
            """).build();
    }

    @Bean
    ChatClient judge(ChatClient.Builder b) {
        return b.defaultSystem("""
            You are the JUDGE on a merchant-onboarding review committee.
            You see two anonymised sides, Side A and Side B, and the outcome of deterministic fact-checking.
            - Give weight ONLY to claims marked VERIFIED. Ignore UNVERIFIED claims. Penalise sides that made FALSE claims.
            - Score each side 0-100 on the strength of its verified evidence and quality of rebuttals.
            - recommendation: APPROVE, REJECT or ESCALATE (escalate when evidence is mixed or a senior review policy applies).
            - confidence: 0.0-1.0.
            - keyPoints: 3-5 short bullet strings. rationale: max 120 words. Refer to sides as "Side A" / "Side B".
            """).build();
    }
}