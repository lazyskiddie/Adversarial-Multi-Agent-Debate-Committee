package com.multi_Agent.debate;

import com.multi_Agent.debate.Models.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class CaseRepository {
    private final JdbcClient db;
    private final ObjectMapper om;

    public CaseRepository(JdbcClient db, ObjectMapper om) {
        this.db = db;
        this.om = om;
    }

    private static List<Object> p(Object... v) {
        return Arrays.asList(v);
    }

    private String json(Object o) {
        try {
            return o == null ? null : om.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // cases
    public void createCase(String id, String merchantId, int rounds) {
        db.sql("insert into cases(id, merchant_id, rounds, status) values (?,?,?,?)")
                .params(p(id, merchantId, rounds, Status.CREATED.name())).update();
    }

    public Optional<Map<String, Object>> findCase(String id) {
        return db.sql("select * from cases where id=?").params(p(id)).query().listOfRows().stream().findFirst();
    }

    // Atomic compare-and-set. Returns false if the case was not in the 'from' state
    public boolean transition(String id, Status from, Status to) {
        return db.sql("update cases set status=? where id=? and status=?")
                .params(p(to.name(), id, from.name())).update() == 1;
    }

    public void setStatus(String id, Status s) {
        db.sql("update cases set status=? where id=?").params(p(s.name(), id)).update();
    }
    // events
    public void saveEvent(String caseId, DebateEvent e) {
        db.sql("insert into debate_events(case_id, type, agent, round_no, content, data) values (?,?,?,?,?,?)")
                .params(p(caseId, e.type(), e.agent(), e.round(), e.content(), json(e.data()))).update();
    }

    public List<DebateEvent> events(String caseId) {
        return db.sql("select type, agent, round_no, content, data from debate_events where case_id=? order by id")
                .params(p(caseId))
                .query((rs, i) -> {
                    Object data = null;
                    String raw = rs.getString("data");
                    try { if (raw != null) data = om.readTree(raw); } catch (JsonProcessingException ignored) {}
                    return new DebateEvent(rs.getString("type"), rs.getString("agent"),
                            rs.getInt("round_no"), rs.getString("content"), data);
                }).list();
    }

    public List<Map<String, Object>> arguments(String caseId) {
        return db.sql("select agent, round_no, content from debate_events where case_id=? and type='ARGUMENT_DONE' order by id")
                .params(p(caseId)).query().listOfRows();
    }

    // claims
    public void saveClaim(String caseId, String agent, int round, VerifiedClaim v) {
        Claim c = v.claim();
        db.sql("""
            insert into claims(case_id, agent, round_no, claim_text, claim_type, source_id, field_name, stated_value, status, actual_value)
            values (?,?,?,?,?,?,?,?,?,?)""")
                .params(p(caseId, agent, round, c.text(), c.type(), c.sourceId(), c.field(), c.statedValue(),
                        v.status(), v.actualValue())).update();
    }

    public List<Map<String, Object>> claims(String caseId) {
        return db.sql("select * from claims where case_id=? order by id").params(p(caseId)).query().listOfRows();
    }

    // verdict / decision
    public void saveVerdict(String caseId, Verdict v) {
        db.sql("""
            insert into verdicts(case_id, advocate_score, skeptic_score, advocate_fact_ratio, skeptic_fact_ratio,
                                 recommendation, confidence, rationale, key_points) values (?,?,?,?,?,?,?,?,?)""")
                .params(p(caseId, v.advocateScore(), v.skepticScore(), v.advocateFactRatio(), v.skepticFactRatio(),
                        v.recommendation(), v.confidence(), v.rationale(), json(v.keyPoints()))).update();
    }

    public Optional<Verdict> findVerdict(String caseId) {
        return db.sql("select * from verdicts where case_id=?").params(p(caseId))
                .query((rs, i) -> {
                    List<String> kp = List.of();
                    try {
                        String raw = rs.getString("key_points");
                        if (raw != null) kp = om.readValue(raw, new TypeReference<List<String>>() {});
                    } catch (JsonProcessingException ignored) {}
                    return new Verdict(rs.getInt("advocate_score"), rs.getInt("skeptic_score"),
                            rs.getDouble("advocate_fact_ratio"), rs.getDouble("skeptic_fact_ratio"),
                            rs.getString("recommendation"), rs.getDouble("confidence"),
                            kp, rs.getString("rationale"));
                }).optional();
    }

    public void saveDecision(String caseId, Decision d) {
        db.sql("insert into decisions(case_id, decision, note, decided_by) values (?,?,?,?)")
                .params(p(caseId, d.decision(), d.note(), d.decidedBy())).update();
    }

    public Optional<Map<String, Object>> findDecision(String caseId) {
        return db.sql("select * from decisions where case_id=?").params(p(caseId)).query().listOfRows().stream().findFirst();
    }

    // reference data
    public List<Map<String, Object>> merchants() {
        return db.sql("select id, name from merchants order by id").query().listOfRows();
    }

    public Optional<Map<String, Object>> merchant(String id) {
        return db.sql("select * from merchants where id=?").params(p(id)).query().listOfRows().stream().findFirst();
    }

    public Optional<Map<String, Object>> policy(String code) {
        return db.sql("select * from policy_clauses where code=?").params(p(code)).query().listOfRows().stream().findFirst();
    }

    public List<Map<String, Object>> policies() {
        return db.sql("select * from policy_clauses order by code").query().listOfRows();
    }

    // reporting
    public List<Map<String, Object>> claimSummary(String caseId) {
        return db.sql("select agent, status, count(*) as n from claims where case_id=? group by agent, status order by agent, status")
                .params(p(caseId)).query().listOfRows();
    }

    // Cases where the human's decision differs from the judge's recommendation (ESCALATE always counts as different)
    public List<Map<String, Object>> disagreements() {
        return db.sql("""
            select c.id as case_id, c.merchant_id, v.recommendation as judge_recommendation, v.confidence,
                   d.decision as human_decision, d.note, d.decided_by, d.decided_at
            from decisions d
            join verdicts v on v.case_id = d.case_id
            join cases c on c.id = d.case_id
            where v.recommendation <> d.decision
            order by d.decided_at desc""").query().listOfRows();
    }

    public List<Map<String, Object>> recentCases() {
        return db.sql("""
            select c.id, c.merchant_id, c.status, c.created_at, v.recommendation, d.decision
            from cases c left join verdicts v on v.case_id = c.id left join decisions d on d.case_id = c.id
            order by c.created_at desc limit 50""").query().listOfRows();
    }

    public String evidenceText(String merchantId) {
        StringBuilder sb = new StringBuilder();
        merchant(merchantId).ifPresentOrElse(row -> {
            sb.append("MERCHANT PROFILE (cite as merchant:").append(merchantId).append(".<field>):\n");
            row.forEach((k, v) -> sb.append("- ").append(k).append(": ").append(v).append('\n'));
            sb.append("Units: chargeback_rate and refund_rate are percentages; monthly_volume and avg_ticket are INR.\n");
        }, () -> sb.append("No merchant found with id ").append(merchantId).append('\n'));
        sb.append("\nPOLICY CLAUSES (cite by code):\n");
        policies().forEach(p -> sb.append(p.get("code")).append(" (").append(p.get("title"))
                .append("): ").append(p.get("clause_text")).append('\n'));
        return sb.toString();
    }
}