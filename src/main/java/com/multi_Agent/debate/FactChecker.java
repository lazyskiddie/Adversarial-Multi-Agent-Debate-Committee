package com.multi_Agent.debate;

import com.multi_Agent.debate.Models.Claim;
import com.multi_Agent.debate.Models.VerifiedClaim;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

// Deterministic: no LLM involved. Checks claims against the database only
@Service
public class FactChecker {
    private final CaseRepository repo;

    public FactChecker(CaseRepository repo) {
        this.repo = repo;
    }

    public VerifiedClaim check(Claim c) {
        try {
            String type = c.type() == null ? "OTHER" : c.type().toUpperCase(Locale.ROOT);
            return switch (type) {
                case "NUMBER" -> number(c);
                case "POLICY" -> policy(c);
                default -> new VerifiedClaim(c, "UNVERIFIED", null);
            };
        } catch (Exception e) {
            return new VerifiedClaim(c, "UNVERIFIED", null);
        }
    }

    private VerifiedClaim number(Claim c) {
        // sourceId looks like "merchant:M1001"
        String src = c.sourceId() == null ? "" : c.sourceId();
        if (!src.startsWith("merchant:")) return new VerifiedClaim(c, "FALSE", "unknown source");
        Optional<Map<String, Object>> row = repo.merchant(src.substring("merchant:".length()).trim());
        if (row.isEmpty()) return new VerifiedClaim(c, "FALSE", "no such merchant");

        String key = snake(c.field());
        if (!row.get().containsKey(key)) return new VerifiedClaim(c, "FALSE", "no such field");
        Object actual = row.get().get(key);
        String stated = c.statedValue() == null ? "" : c.statedValue().trim();

        boolean ok;
        if (actual instanceof Number n) {
            BigDecimal a = new BigDecimal(n.toString());
            BigDecimal s = new BigDecimal(stated.replaceAll("[^0-9.\\-]", ""));
            BigDecimal tol = a.abs().multiply(new BigDecimal("0.005")).max(new BigDecimal("0.0001"));
            ok = a.subtract(s).abs().compareTo(tol) <= 0;
        } else {
            ok = String.valueOf(actual).equalsIgnoreCase(stated);
        }
        return new VerifiedClaim(c, ok ? "VERIFIED" : "FALSE", String.valueOf(actual));
    }

    private VerifiedClaim policy(Claim c) {
        Optional<Map<String, Object>> clause = repo.policy(c.sourceId() == null ? "" : c.sourceId().trim());
        if (clause.isEmpty()) return new VerifiedClaim(c, "FALSE", "no such policy clause");
        String text = String.valueOf(clause.get().get("clause_text"));
        String stated = c.statedValue() == null ? "" : c.statedValue().trim();
        boolean ok = stated.isEmpty() || text.toLowerCase(Locale.ROOT).contains(stated.toLowerCase(Locale.ROOT));
        return new VerifiedClaim(c, ok ? "VERIFIED" : "FALSE", text);
    }

    private static String snake(String f) {
        return f == null ? "" : f.trim().replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }
}