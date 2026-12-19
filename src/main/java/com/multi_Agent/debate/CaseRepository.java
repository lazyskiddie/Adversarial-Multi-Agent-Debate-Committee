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
}