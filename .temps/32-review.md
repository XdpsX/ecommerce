# Issue #32 re-review

No remaining P1/P2 findings identified on source review. One low-priority contract inconsistency remains. Full integration verification is blocked by local Docker availability.

## Finding

### P3 - Blank create-slug schema still excludes whitespace

Location: contracts/openapi/ecommerce.yaml:367 (anyOf at 371-372). The empty-string fix works, but slug containing three spaces still matches neither the ASCII slug pattern nor maxLength 0. The description promises blank generation; BrandService.createSlug uses String.isBlank() and derives a slug for this input. Schema-driven validation still disagrees with supported blank-input behavior. Extend the bounded blank branch and add a whitespace contract/runtime agreement case, keeping nonblank manual and update validation intact. This is a low-priority contract consistency issue, not an observed persistence or security failure.

## Previous findings

1. Compile blocker resolved: test calls persistenceConflict; compilation and 13 unit tests now pass.
2. Empty create slug resolved for the exact empty-string case; the schema and new contract/application test cover it. Whitespace remains the minor finding above.
3. Mandatory race tests implemented on source inspection: same-row update/update and update/delete use persistence barriers and check winner/version/metadata. Both no-op versus real-update orderings use actual transactional service calls and MockMvc; the conflict response checks 409, BRAND_VERSION_CONFLICT and no-store. These new IT could not execute in this review because Docker is unavailable.

## Scope

Reviewed tracked and untracked implementation on feat/32-brand-management-backend-draft, HEAD 7375465aa09dc44c5bf3478a7c7966db9043b5fa, against local phase/2-catalog-management at c5d41bdd21fc714f168dc65e5dc3adcd8a03ede4 and the approved revised plan. Remote freshness unverified. Rechecked persistence, validation, security/error handling, OpenAPI and revised tests. Adapter now maps missing managed entities after an earlier application read to version conflict. No unconditional version increment or unrelated refactor found. No application source, commits, branches, pushes or PRs changed by review.

## Verification

- git diff --check: PASS.
- JAVA_TOOL_OPTIONS=-Duser.timezone=UTC; services/ecommerce/mvnw.cmd -f services/ecommerce/pom.xml -B --no-transfer-progress verify: compilation and Spotless PASS, 13 UT PASS. Full command FAIL: Testcontainers cannot find Docker, six IT classes fail during initialization before their scenarios execute. Log: .agent-work/reviews/32-ecommerce-rereview.log.
- Elevated docker ps independently confirms missing Docker Desktop Linux engine pipe. Docker was not started/reconfigured. This is an environment blocker, not evidence of a Brand regression.
- Direct declared schema pattern/empty-alternative check: empty accepted, acme accepted, three spaces rejected. Compared with source String.isBlank behavior. No external validator installed.
- Identity not rerun because its sources/migration/tests are unchanged since prior review (18 UT + 36 IT passed). That is historical verification, not a fresh run.

## Remaining risks

Rerun full Ecommerce verify with Docker available to validate the added PostgreSQL races, HTTP commit-failure mapping and real Identity/Ecommerce flow. P3 Product association/FK protection stays deferred. No architectural decision needed; Media/BFF/Backoffice remain outside scope.
