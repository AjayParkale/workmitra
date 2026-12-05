# Skills guide — WorkMitra (React + Spring Boot + PostgreSQL)

Skills are optional agent instructions. **Our repository AGENTS.md and project documents take priority.** Read skill source before installing or enabling third-party hooks.

## Local project skill

- `.agents/skills/workmitra-feature/SKILL.md` — our local workflow: understand requirements, scope one feature, preserve approved React UI, test, then report.

## Recommended third-party skills — add only when needed

**From Affaan Mustafa's ECC:** https://github.com/affaan-m/ECC

1. `springboot-patterns` — start here when designing Java controllers, services, DTOs, validation, and data access: https://github.com/affaan-m/ECC/blob/main/skills/springboot-patterns/SKILL.md
2. `postgres-patterns` — use during database schema/index design, alongside our own `docs/DATA_MODEL.md`: https://github.com/affaan-m/ECC/blob/main/skills/postgres-patterns/SKILL.md
3. `springboot-security` — use when implementing Spring Security, JWT, access control, and role checks: https://github.com/affaan-m/ECC/blob/main/skills/springboot-security/SKILL.md
4. `api-design` — optional later when formalizing the frontend/backend REST contract: https://github.com/affaan-m/ECC/blob/main/skills/api-design/SKILL.md

Do **not** install ECC's entire suite initially. It contains hooks and agent configurations not needed for a small final-year project. Pick skills by milestone, and review their instructions for any features incompatible with our existing requirements.

**From Ponytail:** https://github.com/DietrichGebert/ponytail

- `ponytail-review` — optional review of a change for duplication and overengineering: https://github.com/DietrichGebert/ponytail/blob/main/skills/ponytail-review/SKILL.md

Ponytail focuses on minimizing code. **Do not** optimize for line count at the expense of understandable naming, tests, safety, or our approved frontend. Prefer it as a *review* rather than an always-on generator.

## How to use (simple)

1. Work from the repository root. Keep optional local skills in the Git-ignored `.agents/` directory.
2. Review `docs/DATA_MODEL.md` and `docs/API_CONTRACT.md` before backend coding.
3. Keep the custom `workmitra-feature` skill enabled. Add **one** relevant third-party skill only when the next milestone needs it.
4. Verify all generated changes with tests and manual checks. No third-party skill guarantees correctness.

Example Codex task prompt:

> Read AGENTS.md, docs/DATA_MODEL.md and docs/API_CONTRACT.md. Review the proposed auth database model and API contract for a React + Spring Boot + PostgreSQL local-worker marketplace. List only necessary decisions, without editing our finalized Frontend or implementing backend code yet.
