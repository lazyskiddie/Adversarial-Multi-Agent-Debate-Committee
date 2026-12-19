package com.multi_Agent.debate;

import com.multi_Agent.debate.Models.DebateEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Fan-out for live events. Each case has a replaying sink, so a browser that connects late
// (or reconnects) gets the full debate so far. Everything except raw TOKEN events is also
// persisted, so the debate can be rebuilt after a server restart.
@Service
public class EventBus {
    private final Map<String, Sinks.Many<DebateEvent>> sinks = new ConcurrentHashMap<>();
    private final CaseRepository repo;

    public EventBus(CaseRepository repo) {
        this.repo = repo;
    }

    private Sinks.Many<DebateEvent> sink(String caseId) {
        return sinks.computeIfAbsent(caseId, id -> {
            Sinks.Many<DebateEvent> s = Sinks.many().replay().all();
            boolean finished = false;
            for (DebateEvent e : repo.events(id)) {           // history after a restart
                s.tryEmitNext(e);
                finished |= "FINAL".equals(e.type());
            }
            if (finished) s.tryEmitComplete();
            return s;
        });
    }

    public void publish(String caseId, DebateEvent e) {
        if (!"TOKEN".equals(e.type())) repo.saveEvent(caseId, e);
        Sinks.Many<DebateEvent> s = sink(caseId);
        synchronized (s) {                                     // tokens and tool events arrive from different threads
            s.tryEmitNext(e);
            if ("FINAL".equals(e.type())) s.tryEmitComplete();
        }
    }

    public Flux<DebateEvent> stream(String caseId) {
        return sink(caseId).asFlux();
    }
}
