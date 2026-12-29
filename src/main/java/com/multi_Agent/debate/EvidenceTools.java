package com.multi_Agent.debate;

import com.multi_Agent.debate.Models.DebateEvent;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

// The single evidence source both debaters share, so the debate is fair
@Component
public class EvidenceTools {
    private final CaseRepository repo;
    private final EventBus bus;

    public EvidenceTools(CaseRepository repo, EventBus bus) {
        this.repo = repo;
        this.bus = bus;
    }

    @Tool(description = "Get the authoritative profile of a merchant. Values are exact; quote them exactly as returned.")
    public String getMerchantProfile(@ToolParam(description = "Merchant id, e.g. M1001") String merchantId,
                                     ToolContext ctx) {
        emit(ctx, "getMerchantProfile(" + merchantId + ")");
        return repo.merchant(merchantId.trim()).map(row -> {
            StringBuilder sb = new StringBuilder("Merchant profile (cite as merchant:" + merchantId + ", field = name shown):\n");
            row.forEach((k, v) -> sb.append("- ").append(k).append(": ").append(v).append('\n'));
            sb.append("Units: chargeback_rate and refund_rate are percentages; monthly_volume and avg_ticket are INR.");
            return sb.toString();
        }).orElse("No merchant found with id " + merchantId);
    }

    @Tool(description = "List all onboarding policy clauses with their codes. Cite clauses by code, e.g. POL-1.1.")
    public String listPolicies(ToolContext ctx) {
        emit(ctx, "listPolicies()");
        StringBuilder sb = new StringBuilder();
        repo.policies().forEach(p -> sb.append(p.get("code")).append(" (").append(p.get("title")).append("): ")
                .append(p.get("clause_text")).append('\n'));
        return sb.toString();
    }

    private void emit(ToolContext ctx, String call) {
        Map<String, Object> m = ctx.getContext();
        bus.publish((String) m.get("caseId"),
                new DebateEvent("TOOL_CALL", (String) m.get("agent"), (Integer) m.get("round"), call, null));
    }
}
