# CR #46 — Architecture & Roadmap Realignment

## Recommended scope and approach

Deliver one documentation-only CR that makes the approved multi-vendor foundation canonical before Product work. Preserve implemented P1/P2 behavior and accepted ADR history. Correct stale current-state statements against source; label new Shop/ownership capabilities as approved design awaiting #47–#49. Do not promote the temporary P2.5 implementation plan into durable documentation.

Authority: [Issue #46](https://github.com/XdpsX/ecommerce/issues/46), the Architecture Realignment Brief, and approved T01–T08 feedback. The [old P2.5 snapshot](p2.5-multi-vendor-foundation.md) is superseded: it contains pre-review decisions and is not the revised approved baseline. Approved T01–T08 and current issue #46 take precedence, including Owner slug editing, deferred Catalog Lookup/Preview, current branch naming and P3 amendment timing. No approved business decisions need reopening.

Approved with F01–F04 revisions. The subsequent explicit `$cr-implement` invocation authorizes documentation implementation only; Git mutations, GitHub changes and deployment require separate authorization.

## Baseline and integration

- Implementation preflight: current branch `docs/46-architecture-roadmap-realignment-draft`, HEAD `243ec41544c9dd574c99d922e6a551d289a39e73`; tracked working tree clean before edits.
- Target: `phase/2.5-multi-vendor-foundation` (current issue), verified local and remote at `4bb344b1cb48198a484e7baacecd4f147686486b`. Preserve existing branches; no recreation, reset, rebase or force-push.
- Local/remote `develop`: `0d260b43d1f600fe5aaeba7c90ca476b160b7c89`.
- Remote `phase/3-product-sku-pricing`: `c93aab934270631e4b65605489772a0d5afd6b37`; its tree equals develop (`477827b7f710e59b6bb198e9175151989fb15f78`). No independent Product implementation at this inspected baseline.
- Draft and target share merge-base `0d260b43…` but neither tip is an ancestor of the other. The target contains the old P2.5 snapshot; the draft contains the same snapshot plus `.temps/46-plan.md`. The endpoint diff adds only this CR plan, while the merge-base-relative diff includes both temporary files. Preserve existing user work. Before the final phase merge, separately authorize excluding/removing temporary planning artifacts from the deliverable tree, without deleting snapshots or rewriting history under this CR. Review both endpoint and merge-base-relative diffs.
- GitHub currently has two unrelated Dependabot PRs (#28, #30), no open P2.5 PR. Recheck refs, diff and overlapping PRs before implementation; planning did not fetch or mutate Git refs.
- Milestone: **M1 — Multi-vendor Backoffice Foundation**. Phase: **P2.5 — Multi-vendor Foundation**, with no parent GitHub issue; do not create one. Documentation wording does not rename the GitHub milestone or modify its metadata.

## Current behavior and evidence

Paths below resolve from this plan; source records implementation, approved decisions record direction.

| Evidence | Current fact / documentation gap |
| --- | --- |
| [Root README](../README.md), [roadmap](../docs/01-product/roadmap.md), [phase plan](../docs/01-product/milestones/m1-phases.md) | Describe bootstrap/M0, single-shop M1/M2, ownership deferred to M3; phase plan still says BFF unimplemented. These conflict with the approved direction and implemented baseline. |
| [Architecture overview](../docs/03-architecture/README.md), [ADR index](../docs/03-architecture/adr/README.md), [ADR-0002](../docs/03-architecture/adr/0002-admin-authorization-rbac.md) | RBAC remains valid; deferring resource ownership no longer applies. ADR-0001/0002 implementation notes are stale. Overview also links to nonexistent `docs/06-development/documentation.md`. |
| [Ecommerce README](../services/ecommerce/README.md), [security](../services/ecommerce/src/main/java/com/ecommerce/api/config/ResourceServerSecurityConfiguration.java), [migrations](../services/ecommerce/src/main/resources/db/migration/) | Category, Brand, Variant Option APIs and migrations V1–V4 exist. No Shop/Product/SKU schema. Existing scope + permission enforcement, concurrency and master-data invariants must remain intact. |
| [Backoffice router](../web/backoffice/src/app/router/router.tsx), [Backoffice README](../web/backoffice/README.md) | Category list/structure, Brand, Option list/detail and authenticated shell exist. No Shop Workspace/Profile. Preserve DataTable, forms, EN/VI, session and mutation recovery conventions. |
| [Identity design](../docs/03-architecture/identity-service.md), [Identity README](../services/identity/README.md), [token customizer](../services/identity/src/main/java/com/ecommerce/identity/authorization/adapter/oauth2/token/AccessTokenCustomizer.java) | Existing accounts, roles, audience-filtered permissions and multi-audience tokens. Design contains stale no-business-API/future-BFF statements; SHOP_OWNER is future work. |
| [BFF configuration](../services/backoffice-bff/src/main/resources/application.yaml), [BFF README](../services/backoffice-bff/README.md) | OIDC/PKCE, Redis sessions and relay exist; requested scopes currently omit `identity.admin`. Do not document its proposed addition as delivered. |
| [Media design](../docs/03-architecture/media-service.md), [Media README](../services/media/README.md), [Media V2](../services/media/src/main/resources/db/migration/V2__media_upload_intents.sql), [intent controller](../services/media/src/main/java/com/ecommerce/media/asset/adapter/web/MediaUploadIntentController.java) | Private Platform image flows and creator-bound intents exist, not PLATFORM/SHOP isolation. Existing `owner_id` means intent creator, not Shop owner. Preserve recovery and independent lifecycle. |
| [Category](../docs/03-architecture/ecommerce-category.md), [Brand](../docs/03-architecture/ecommerce-brand.md), [Options](../docs/03-architecture/ecommerce-variant-options.md) | Platform dictionaries implemented; Product associations deferred. Brand/Option docs still describe their Backoffice integration as future. |
| [Compose](../infra/compose/compose.local.yml), [infra README](../infra/README.md), [runner README](../tooling/scripts/README.md) | Optional Identity/BFF/Media development containers exist alongside host Ecommerce/Vite; architecture overview's reserved-only Compose description is stale. |
| [Organization](../docs/06-development/code-organization.md), [testing](../docs/06-development/testing.md), [workflow](../docs/06-development/workflow.md) | Organization still limits cache concerns to single-shop and calls BFF integration future. Retain layering, proportional tests and explicit authorization policy while updating these assumptions. |

## Intended documentation content

### Product direction and phase boundaries

- Multi-vendor by design, single-shop operation initially, incremental capability delivery. M1 foundation must support representative two-Shop isolation from the first Shop-owned capability; this is not delivery of all marketplace features.
- M1 **Multi-vendor Backoffice Foundation**, M2 **Storefront & Customer Commerce**, M3 **Marketplace Expansion**. Keep P1/P2 and P3–P7 numbering; insert P2.5 before Product implementation. P4–P7 inherit Shop context without expanding their unapproved detailed requirements.
- Four primary CRs: [#46](https://github.com/XdpsX/ecommerce/issues/46) → [#47](https://github.com/XdpsX/ecommerce/issues/47) → [#48](https://github.com/XdpsX/ecommerce/issues/48) → [#49](https://github.com/XdpsX/ecommerce/issues/49) → P2.5 Integration & Verification → P3. Integration is a completion gate, not a fifth research issue. Docs describe intended sequence; GitHub remains live status authority.
- Preserve existing P3 branch. After accepted P2.5 merges into develop, synchronize P3 by an authorized normal reviewed merge. No Product implementation or #41–#45 amendment within #46. Those amendments require separate authorization after #46 acceptance and remain gated by P2.5.

### Shop, Identity and workspace

- Ecommerce owns Shop; exactly one immutable non-null `owner_id` references an existing Identity UUID logically, without cross-DB FK. An account may own multiple Shops; no Membership, Staff, invitations, Merchant/Organization or separate seller identity.
- UUID global; slug globally unique (1–100 lowercase ASCII URL-safe characters); name trim/NFC 1–100 Unicode code points; nullable description ≤4000 code points; initial currency VND; version and actor/timestamp audit. No additional business code.
- Creation PENDING/PRIVATE, explicit PENDING→ACTIVE and owner re-verification. PENDING Owner preparation allowed. Operational status and visibility independent. No automatic activation, hard deletion or transfer; SUSPENDED/CLOSED transitions deferred.
- Admin and Owner may edit name, description, slug and visibility through versioned paths sharing global slug constraints. Admin assigns initial Owner/currency at create and activates; Owner cannot change these. Slug history/redirects deferred M2.
- Identity owns accounts and global permission grants; SHOP_OWNER global role is separate from live Ecommerce ownership. Operation permission AND current ownership; no implicit Platform Admin Shop-business override, JWT Shop lists, hardcoded/default Shop, or browser assertions as authority. Platform provisioning APIs remain explicit administrative capabilities, not an override of Owner operations.
- Separate existing account creation, explicit role grant preserving current roles, eligible account selection/detail, independent Ecommerce eligibility verification, PENDING Shop creation, activation. No hidden grants, normal SQL provisioning or distributed transaction. Standalone Account Management UI deferred P7. Exact executable procedure/client upgrades belong #47.
- Keep OIDC/PKCE, server-side Redis sessions, validated multi-audience tokens, recipient-specific validation, Problem Details and permission snapshots/account-disable limitations. Do not claim Identity currently enforces an explicit scope gate merely because the delegated workflow will require `identity.admin`.
- Workspace capabilities are server-derived. Explicit Shop selection/discovery, scoped queries/counts/recovery, permission-based navigation, subject + workspace generation fencing of caches/drafts/uploads/late callbacks; same principal switching Shops must isolate state. Preserve dirty navigation and uncertain-write recovery; no automatic unsafe replay.

### Platform master data, Product and Media boundaries

- Category/Brand/Option/Value stay Platform master data, without Shop IDs on every table. New Category assignment requires its entire ancestor chain ACTIVE; Brand ACTIVE; PRIVATE permits authorized internal assignment. Existing inactive references survive unrelated edits and publish/republish. Option/Value ACTIVE required for new selections/combinations/reactivation; already-active SKUs remain valid after dictionary deactivation, including pricing/inventory operations.
- Product storefront visibility: PUBLISHED AND Shop ACTIVE AND Shop PUBLIC, with future moderation only when introduced. Category/Brand flags and Inventory do not directly gate it. Preserve valid metadata/active valid priced SKU publication safeguards; publication is not a new master-data association. Visible Product and sellable SKU are distinct concepts.
- Record deferred identity rules without creating schema: immutable Product Shop, global Product/SKU UUIDs, Product slug per Shop, SKU code per Shop, combinations per Product including inactive history, no assumed global barcode uniqueness; SKU price currency comes from Shop.
- Category/Brand lookup permissions/contracts/clients/UI go to #41; Option/Value equivalents #42. Shop-side master-image preview only evaluated in #41 if consumed. No speculative lookup permission or preview API in P2.5.
- Media is file infrastructure, Cloudinary retained. Immutable PLATFORM or SHOP(shopId) scope belongs to both asset and intent, separate from creator/uploader. Scope comes from trusted persisted context, including worker finalization. Existing Platform routes become PLATFORM-only in #49, not an administrative bypass.
- Ownership controls management; content visibility controls viewing. Shop-private access protected; future public Product images cannot require viewer ownership. Ecommerce owns content visibility, not Media publication state. Preserve current Platform Category/Brand preview/upload flows; public delivery M2.
- New/changed Category/Brand image SET requires PLATFORM + READY in #49. KEEP/REMOVE/unrelated updates remain available during Media outage; missing assets use placeholders. Independent lifecycle persists: no automatic deletion on cancel/replace/remove/failure/archive, no reference tracking, no unused READY TTL, no library/picker/manual UUID entry.
- Future #44 gallery upload-only; same-Shop READY media; global `UNIQUE(media_id)` within current gallery associations prevents simultaneous cross-Product attachment. No lifetime reuse ban/history registry. SKU images refer to own Product gallery; no gallery schema in P2.5.

### Cross-service trust and readiness

- Reuse validated multi-audience user tokens to trusted server-configured endpoints. Each recipient enforces its own audience and applicable scope/permissions; principal from verified token. No actor headers, arbitrary redirects, token/signed-URL logs, new machine authentication or generic authorization framework.
- Narrow access checks are leaf operations; remote verification outside DB transactions/provider locks, bounded timeouts plus finite pools/inflight/queues/admission. Fail closed, no automatic mutation replay. Preserve JWT snapshot limitations and existing lifecycle/provider findings.
- Four separate readiness categories: approved implementation/dependencies; disposable V1/V2 migration rehearsal; authorized actual-data rollout inventory/cutover; actual-provider feature enablement. Lack of deployment DB access does not block development or prove existing data is PLATFORM.
- Actual rollout needs verified provenance/unknown resolution, sanitized baselines, backups/recovery, issuance pause retaining recovery, old-node drain/replacement and validation before Shop enablement. Never return to unsafe pre-isolation Media binaries once SHOP rows exist.
- #49 must prove actual Media→Ecommerce ownership calls with real-issued tokens under concurrency, slow/unavailable dependency, pool exhaustion, timeout propagation, released resources, failure isolation and recovery. #44 separately proves the actual Ecommerce→Media→Ecommerce return hop. Mocks do not prove either runtime path or Cloudinary gates; no fake Product endpoints now.

## Ordered implementation steps and likely files

The seven documentation steps below are authorized by the explicit `$cr-implement` invocation. Use `$docs-update` for approved durable documentation work; no application implementation is needed.

| Step | Files | Intended change |
| --- | --- | --- |
| 1 | `README.md`; `docs/01-product/roadmap.md`; `docs/01-product/milestones/m1-phases.md` | Correct verified P1/P2 baseline, milestone outcomes and phase dependencies. Distinguish implemented capabilities from accepted direction; remove resolved P1/P2 questions while retaining genuinely undecided future fulfillment/payment/refund details. |
| 2 | New `docs/03-architecture/adr/0004-multi-vendor-ownership-foundation.md`; new `docs/03-architecture/ecommerce-shop.md`; ADR index | Recheck next free ADR ID (0004 at inspection); record approved decision, alternatives/consequences and scoped supersession. Shop doc is canonical for ownership, fields, lifecycle, permission matrix and workspace policy, explicitly not implemented. |
| 3 | ADR-0002; ADR-0001; ADR-0003 | ADR-0002 gains a scoped supersession note/link for its deferred-ownership assumption while preserving original rationale and RBAC decision. ADR-0001 may gain a dated implementation note; retain original historical context. ADR-0003 gains only a relevant ownership cross-reference, preserving provider findings, exceptions and unresolved gates. Do not mark all RBAC superseded. |
| 4 | `docs/03-architecture/README.md`; `identity-service.md`; `ecommerce-category.md`; `ecommerce-brand.md`; `ecommerce-variant-options.md`; `media-service.md` | Correct current-state drift; link canonical Shop/ADR guidance; document assignment/publication/trust/lifecycle boundaries and deferred consumers. Do not duplicate the full temporary implementation plan. |
| 5 | `docs/06-development/code-organization.md`; `workflow.md`; `testing.md` | Update old single-shop/cache/BFF assumptions; record scoped state and two-Shop test requirements, real-token vs mocked/provider evidence and separate readiness gates. Keep current layering/test/authorization rules. |
| 6 | `services/{identity,ecommerce,media,backoffice-bff}/README.md`; `web/backoffice/README.md`; `infra/README.md`; `tooling/scripts/README.md` | Only scoped corrections and links to approved future guidance where needed. Preserve existing runnable commands and existing limitations. No invented Shop commands, routes, env keys or currently available Owner screens. Leave already-correct content intact. |
| 7 | `docs/README.md`; architecture/ADR indices; changed relative links | Make new guidance discoverable; fix the nonexistent documentation-governance link by linking actual conventions. Review all changed links and terminology. |

Operational implementation docs (`local-demo-setup.md`, `environment-variables.md`, detailed direct-upload operations) receive runnable procedures/configuration in #47–#49 once implemented. #46 may link existing provider-gate guidance, but does not rewrite provider evidence or fabricate new configuration.

## Acceptance and verification

No application tests or generated clients are necessary for this docs-only CR. Do not run mutating formatters, migrations, builds or provider operations merely to validate prose.

1. Review the phase-base diff and file allowlist: only approved Markdown paths, no source/config/SQL/OpenAPI/generated output or unrelated changes. `git diff --check <base>...HEAD` plus working-tree diff checking as appropriate; recheck final complete diff after any authorized edits.
2. Validate changed Markdown relative file links from each containing file, including new doc/index links and existing fragments touched by edits. Exclude external URLs from local-path checks; verify Markdown headings for touched anchors. Report external links not checked.
3. Compare current-state claims directly to source/controllers/schema/config/router. Pay special attention to intent creator vs Shop owner, current BFF scopes, Platform image assignment checks not yet implemented, existing JWT limits and direct-upload release flags.
4. Search affected docs for stale M0/single-shop/skeleton/not-implemented/Membership/ABAC/lookup assertions. Classify every remaining occurrence: historical context, initial one-Shop operation, future decision or stale guidance. Do not bulk-replace historical ADR text or legacy references.
5. Read the documents as one narrative: the same ownership/slug rights, independent master data/publication, current-association gallery rule, four-CR order and four readiness categories must appear consistently through canonical links.
6. Map every issue #46 acceptance criterion to changed sections: direction/two-Shop tests; four CRs/P3 gate; ownership/authorization; assignment/publication/Media; deferrals; history/links/implementation labels; readiness separation. No live status checklist in durable docs.
7. Inspect for credentials, bearer/signed URL leakage, unsupported rollout/provider success claims and accidental API promises. Check CI filters before reporting skipped jobs: Backoffice CI explicitly excludes its Markdown files; do not treat absent docs-only app jobs as runtime evidence.

Planning checks already performed: Git clean status/diff check, ignored artifact location, local/remote branch SHAs and tree comparison, current issue read, open-PR inventory, source/document inspection. One initial BFF config lookup used `.yml`; corrected to existing `.yaml` and verified scope value. No runtime, deployment inventory or live provider checks performed.

## Risks, assumptions and handoff

- **Primary risk: approved design presented as delivered.** Put clear status notes beside proposed ownership/security behavior and link #47–#49; preserve accurate descriptions of current permission-only Media management and existing image references.
- **ADR history:** supersede only the old ownership deferral. RBAC, BFF security, Cloudinary choices and negative findings remain valid. New ADR records decisions already approved, not a new architecture proposal.
- **Scope drift:** details of executable provisioning, client scope upgrades, new schema/API, precise deployment config and future catalog previews belong their implementation CRs. #46 is not authorization to perform them.
- **Baseline movement:** refs were verified during planning; repeat before implementation. User-created branch/snapshot changes must be preserved. Current authoritative target is the issue's suffixed phase branch, not the older plan's `phase/2.5` string.
- **External state:** milestone title, Project status and #41–#45 bodies are not automatically changed. Mismatched GitHub wording is an external follow-up requiring separate authorization, not a docs implementation blocker.
- **Deployment/provider:** no actual-data provenance or provider guarantees inferred from fixture/mocked coverage. Existing release gates remain open until independently evidenced.
- **Temporary artifact cleanup:** `.temps/46-plan.md` and `.temps/p2.5-multi-vendor-foundation.md` are review artifacts, not permanent CR #46 deliverables. Preserve them under current authorization; before the final phase merge, obtain authorization for their exclusion/removal from the deliverable tree while preserving user work/history. The implementation handoff must report this outstanding cleanup.
- Implementation was explicitly authorized through `$cr-implement` after approval of F01–F04; the branch/HEAD/phase ancestry and clean working tree were rechecked before edits. No commits, push or PR without separate authorization.
