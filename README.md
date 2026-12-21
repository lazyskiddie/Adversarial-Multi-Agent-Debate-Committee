# Adversarial-Multi-Agent-Debate-Committee
(merchant onboarding demo)

Java 21 · Spring Boot 3.4 · Spring AI 1.0 (Gemini via OpenAI-compatible endpoint) · MySQL 8 · SSE streaming

## Run
Prerequisites: JDK 21, Maven, and a local MySQL 8 server on port 3306.

```bash
# 1) MySQL: the app creates the "debate" database itself (createDatabaseIfNotExist=true).
#    Default credentials are root/root. Change them in src/main/resources/application.yml,
#    or create a user, e.g.:
#      CREATE USER 'debate'@'localhost' IDENTIFIED BY 'debate';
#      GRANT ALL ON debate.* TO 'debate'@'localhost';
#    (a non-root user also needs: GRANT CREATE ON *.* ... or create the DB first: CREATE DATABASE debate;)

# 2) Run
export GEMINI_API_KEY=...            # from Google AI Studio
export GEMINI_MODEL=gemini-3.8-flash # optional; any current Gemini Flash model id
mvn spring-boot:run
# open http://localhost:8080   (audit view: /audit.html)
```
Flyway creates the schema and seeds 3 merchants (M1001 clean, M1002 risky, M1003 high-risk MCC) and 5 policy clauses.

## API
| Method | Path | Purpose |
|---|---|---|
| GET | /api/merchants | list merchants |
| POST | /api/cases | `{merchantId, rounds}` -> `{id}` |
| POST | /api/cases/{id}/start | begin debate (CREATED -> DEBATING) |
| GET | /api/cases/{id}/stream | SSE: TOKEN, TOOL_CALL, ARGUMENT_DONE, FACT_CHECK, JUDGE_SCORE, AWAITING_HUMAN, FINAL |
| GET | /api/cases/{id} | case + verdict + decision |
| GET | /api/cases | recent cases |
| GET | /api/cases/{id}/audit | full audit: claims, verdict, decision, timeline, agreement flag |
| GET | /api/reports/disagreements | cases where the human differed from the judge |
| POST | /api/cases/{id}/decision | `{decision: APPROVE\|REJECT, note, decidedBy}` (only in AWAITING_HUMAN) |

## Scoring
final = 0.6 * judge score + 0.4 * (share of that side's claims VERIFIED by the deterministic fact-checker).
Judge confidence < 0.6 forces recommendation = ESCALATE. A human decision that differs from the judge requires a note.

## Gemini notes
- Spring AI's OpenAI client is pointed at `https://generativelanguage.googleapis.com/v1beta/openai` with path `/chat/completions`; your Gemini key is sent as the bearer token.
- Change the model with `GEMINI_MODEL`. If tool calling fails with a "thought signature" error, switch to a Gemini 2.5 Flash model id.
