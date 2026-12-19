package com.multi_Agent.debate;

import com.example.debate.Models.*;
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
}