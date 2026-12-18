package com.multi_Agent.debate;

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


}