# Engineering conventions

Canonical engineering rules for this monorepo. Agent-specific permissions and skill routing are in [AGENTS.md](../../AGENTS.md).

## Scope and boundaries

- Prefer incremental, approved changes to unrelated rewrites. Existing code is evidence of current behavior, not necessarily the target architecture.
- During bootstrap, `services/` holds backend skeletons and `web/` holds frontends. Do not bulk-migrate legacy business code incidentally.
- Respect application and service boundaries; separate transport, business rules and persistence concerns where appropriate.
- Identify affected applications, data ownership, producers, consumers and integration contracts before cross-service changes.
- Preserve observable behavior unless approved scope changes it; document migrations, compatibility and rollout requirements.
- Avoid speculative infrastructure, dependencies, shared libraries and abstractions without demonstrated need.

## Maintainability

- Search for existing implementations and library capabilities before adding code.
- Prefer straightforward, readable code over minimum line count or speculative abstractions.
- Reuse genuinely shared behavior; do not eliminate incidental duplication by coupling unrelated domains or adding unnecessary indirection.
- Treat quality findings as review evidence, not a mandate to optimize metrics. Preserve correctness, security and data integrity.

## Reuse and ownership

- Before adding a helper, component, hook or abstraction, search beyond the current feature where relevant and check installed framework/library capabilities.
- Compare behavior, callers, validation, errors and edge cases before consolidating similar code. Keep distinct business policies separate even when they share mechanics.
- Keep private implementation private; place feature behavior with its owner; use service-local shared code only for demonstrated service-wide technical responsibilities. Persistence and external integrations stay behind their owning boundaries.
- Prefer top-level types for transport, commands/results and other types with an independent boundary responsibility. Keep records nested when they are genuinely private implementation details.
- Do not add generic `CommonUtils`/`BaseService` buckets, speculative wrappers or cross-service runtime sharing. Reviewers should note remaining semantic duplication and extraction coupling explicitly.

## Lombok

Adopt Lombok incrementally in the five backend services after the version, compiler-processor, packaging, IDE, formatter and scanner setup is verified. This is a target convention; it does not authorize mass migration or a dependency change.

- Prefer `@RequiredArgsConstructor`, `@Slf4j`, `@Getter` and selective `@Setter` when they make the class clearer.
- Use `@Builder` only when construction has enough optional or grouped values to benefit. Use framework-required `@NoArgsConstructor` and selective `@AllArgsConstructor` only where necessary.
- Retain records, explicit constructors and domain methods when they communicate invariants or intent better.
- Avoid default `@Data` and `@SneakyThrows`, unrestricted setters that bypass invariants, sensitive/lazy values in generated `toString`, and unreviewed entity `equals`/`hashCode` generation.

See [Ecommerce persistence](persistence.md) for the pending processor and build verification gate.

## Code organization

Follow [code organization](code-organization.md) for backend and frontend feature organization, responsibility and dependency boundaries, and justified exceptions. Apply it to new code and scoped refactors; internal packages and folders may vary by capability.

For all backend services, that guide defines the approved separation between root `config`, service-local technical `shared` responsibilities and feature-owned layers/adapters. Existing placements migrate within an approved scope; the convention alone does not authorize code changes.

## Input validation and normalization

Declare structural input constraints with the installed validation framework; reuse existing constraints before writing validators. Normalize text explicitly before constraints that apply to the canonical value, preserving each feature's trim, null/default and Unicode code-point rules. Validate structural input once at each ingress boundary: HTTP controllers, message consumers, CLI adapters or scheduled-job input boundaries as applicable. Services receive validated input and enforce business invariants; do not repeat framework validation on service methods solely for hypothetical callers, or wrap validation failures in business exceptions. A new ingress caller owns its input validation. Use enums for closed sets while preserving exact wire values and rejecting numeric JSON ordinals. Business invariants, cross-field operations and database concurrency remain with their owning use cases and persistence. Preserve established error codes and distinguish body-field errors from query-parameter errors.

## Security and contracts

- Do not expose secrets, sensitive data or untrusted HTML. Check authentication and authorization at relevant boundaries.
- Assess consumer compatibility before modifying HTTP APIs, events, shared schemas or configuration interfaces.
- Follow the [HTTP error contract](../04-contracts/http-errors.md) for REST error responses and protocol-specific exceptions. Map application/domain exceptions centrally with `@RestControllerAdvice` in HTTP adapters; controllers should not repeat `try/catch` solely to choose an HTTP status. Local catches are appropriate for a concrete recovery or endpoint-specific behavior. Security-filter failures need entry points/access-denied handlers; advice does not replace them.

## Documentation

- Update durable documentation when architecture, contracts, service ownership, environment variables or developer commands change, within approved scope.
- Application source and checked-in configuration evidence current implementation; approved ADRs document intent and may not yet be implemented. Do not silently rewrite an ADR to match code.
- Checked-in OpenAPI/event schemas define machine-readable contracts; verify generated output and consumers where applicable.
- Link to canonical documents instead of duplicating rules; clearly label proposed versus implemented behavior.
- Superpowers specs and plans are tracked workflow artifacts under `docs/superpowers/`; distinguish them from implemented behavior. Other temporary reviews, QA drafts and walkthroughs belong inline. Promote only approved reusable knowledge to other tracked documentation.
- Check changed relative Markdown links from their containing files; verify documented commands and configuration keys against source. Review for secrets, unsupported claims and unrelated edits. Report checks run and skipped; do not claim unverified external links were checked.
- Documentation audits are read-only. Use `$docs-audit` for findings and `$docs-update` only for approved changes. Do not create ADRs without approval.

## Testing and verification

Follow [testing strategy](testing.md) for test types, selection, naming, TDD, snapshots and CI expectations. Keep verification risk-proportionate; report exact commands, outcomes, skipped checks and residual risks. Do not run source-mutating formatting during read-only review.
