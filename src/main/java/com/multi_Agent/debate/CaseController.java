package com.multi_Agent.debate;

import com.example.debate.Models.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.*;

@RestController
@RequestMapping("/api")
public class CaseController {
    private final CaseRepository repo;
    private final EventBus bus;
    private final DebateOrchestrator orchestrator;
    private final int defaultRounds;

    public CaseController(CaseRepository repo, EventBus bus, DebateOrchestrator orchestrator,
                          @Value("${debate.default-rounds:2}") int defaultRounds) {
        this.repo = repo;
        this.bus = bus;
        this.orchestrator = orchestrator;
        this.defaultRounds = defaultRounds;
    }

    @GetMapping("/merchants")
    List<Map<String, Object>> merchants() {
        return repo.merchants();
    }

    @PostMapping("/cases")
    ResponseEntity<?> create(@RequestBody CreateCase req) {
        if (req.merchantId() == null || repo.merchant(req.merchantId()).isEmpty())
            return ResponseEntity.badRequest().body(Map.of("error", "Unknown merchant"));
        int rounds = Math.max(1, Math.min(3, req.rounds() == null ? defaultRounds : req.rounds()));
        String id = UUID.randomUUID().toString();
        repo.createCase(id, req.merchantId(), rounds);
        return ResponseEntity.ok(Map.of("id", id));
    }

    @PostMapping("/cases/{id}/start")
    ResponseEntity<?> start(@PathVariable String id) {
        if (!repo.transition(id, Status.CREATED, Status.DEBATING))
            return ResponseEntity.status(409).body(Map.of("error", "Case is not in CREATED state"));
        orchestrator.startAsync(id);
        return ResponseEntity.accepted().build();
    }

    @GetMapping(value = "/cases/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    Flux<DebateEvent> stream(@PathVariable String id) {
        return bus.stream(id);
    }

    @GetMapping("/cases/{id}")
    ResponseEntity<?> get(@PathVariable String id) {
        Optional<Map<String, Object>> c = repo.findCase(id);
        if (c.isEmpty()) return ResponseEntity.notFound().build();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("case", c.get());
        out.put("verdict", repo.findVerdict(id).orElse(null));
        out.put("decision", repo.findDecision(id).orElse(null));
        return ResponseEntity.ok(out);
    }
    // The human-in-the-loop gate. Only works while the case is AWAITING_HUMAN
    @PostMapping("/cases/{id}/decision")
    ResponseEntity<?> decide(@PathVariable String id, @RequestBody Decision d) {
        String decision = d.decision() == null ? "" : d.decision().toUpperCase(Locale.ROOT);
        if (!decision.equals("APPROVE") && !decision.equals("REJECT"))
            return ResponseEntity.badRequest().body(Map.of("error", "decision must be APPROVE or REJECT"));

        Optional<Verdict> verdict = repo.findVerdict(id);
        if (verdict.isEmpty())
            return ResponseEntity.status(409).body(Map.of("error", "No judge verdict yet"));
        boolean differs = !decision.equals(verdict.get().recommendation());
        if (differs && (d.note() == null || d.note().isBlank()))
            return ResponseEntity.badRequest().body(Map.of("error", "A note is required when your decision differs from the judge's recommendation"));

        Status target = decision.equals("APPROVE") ? Status.APPROVED : Status.REJECTED;
        if (!repo.transition(id, Status.AWAITING_HUMAN, target))
            return ResponseEntity.status(409).body(Map.of("error", "Case is not awaiting a human decision"));

        Decision saved = new Decision(decision, d.note(), d.decidedBy() == null || d.decidedBy().isBlank() ? "reviewer" : d.decidedBy());
        repo.saveDecision(id, saved);
        bus.publish(id, new DebateEvent("FINAL", null, 0, saved.note(), saved));
        return ResponseEntity.ok(saved);
    }
}