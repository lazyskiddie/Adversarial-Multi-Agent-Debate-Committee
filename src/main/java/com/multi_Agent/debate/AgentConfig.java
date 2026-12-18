package com.multi_Agent.debate;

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
}