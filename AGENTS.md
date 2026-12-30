# trade-imports-plants-backend: notes for agents

See `README.md` for building and running the service, and `docs/architecture.md` for why the code is shaped as it is.

## Code quality

- A comment describes only the lines below it, and only when a name or extraction cannot. Never describe callers, other modules, a library, the UI or a test. No counts ("the one", "the only").
- Rationale goes in `docs/architecture.md`, never in a comment.
- No ticket keys, backlog or ruling ids, release names or session words in code, comments or test titles.
- No history: no before/after narration, no `REMOVED_*`, no `…BeforeTheChange` names, no "renamed from".
- A name predicts what the code returns and changes. No positional boolean flags, no metaphors. One concept, one name; a rename covers the whole vocabulary.
- Set-up used by two tests goes in the shared helper, such as `IntegrationBase`. Promoting a helper deletes the local copies.
- Every branch that changes an outcome logs once, with the ids support searches by. Log the throwable (Java) or `{ err }` (pino), never only its message, unless the failure is rethrown and logged in full where it is handled: then the line that rethrows it carries only `error.type` and `error.message` ([`docs/best-practices/java/spring-boot.md`](https://github.com/DEFRA/trade-imports-workspace/blob/main/docs/best-practices/java/spring-boot.md) §15). The message is fixed text: each piece of context goes in the field [`docs/best-practices/logging.md`](https://github.com/DEFRA/trade-imports-workspace/blob/main/docs/best-practices/logging.md) maps for it, and a value no field holds goes in `tenant.message`. No personal or sensitive data, bodies included, in any field at any level, apart from the excerpt that guide's Rule 6 allows.
- A test title states what its assertions prove, and the test fails without the change it covers.
- `./mvnw verify` runs Checkstyle with `config/checkstyle/code-quality.xml`. Fix a new violation; never add it to `config/checkstyle/suppressions.xml`.

Canonical text: `.claude/rules/code-quality.md` in the trade-imports-workspace repo.
