# Identity Service — Admin Authentication and Authorization

> **Status:** Core Identity/Ecommerce security and separate BFF integration are implemented. P2.5 SHOP_OWNER/provisioning extensions remain future work; deployment readiness requires separate evidence.
> **Scope:** Existing authentication/entitlements and the approved Shop ownership extension under [ADR-0004](adr/0004-multi-vendor-ownership-foundation.md). Original Issue #11 scope does not limit the current M1 architecture.
> **Related decisions:** [ADR-0001](adr/0001-backoffice-bff-as-api-gateway.md), [ADR-0002](adr/0002-admin-authorization-rbac.md).

## Context and boundaries

Identity and Ecommerce implement the authentication producer and resource-server consumer described here. The Backoffice BFF browser boundary is implemented separately under Issue #14 and uses Identity through OIDC. This document describes approved Identity behavior; source and service READMEs record implementation and operating details.

Identity is the OAuth2/OIDC authorization server and the authority for administrator accounts and security entitlements. The Backoffice BFF is the confidential OAuth2/OIDC client, using Authorization Code flow with PKCE, server-side Redis sessions and token relay, as established by ADR-0001. Its RP-initiated logout ends the current browser's Identity SSO session; it does not revoke previously issued access JWTs. Ecommerce is an independent OAuth2 Resource Server: it must never trust the BFF alone for access control. Browser cookies, CSRF, routing and session management belong to the separate BFF implementation.

The dedicated Storefront BFF supports anonymous reads and [customer carts](ecommerce-cart.md). Identity registers customers through the saved Storefront authorization flow. The storefront-bff client requests openid, profile and storefront.api. Its access tokens target storefront-api only. Already issued access tokens may remain usable until expiration after account disablement or grant revocation. The original Issue #11 excluded BFF implementation, delivered separately; the global SHOP_OWNER role now belongs to approved P2.5 work, using existing Identity accounts.

## Admin authentication lifecycle

- Store administrator accounts and password hashes in Identity-owned PostgreSQL tables. Never store plaintext credentials or log credentials, tokens or secrets.
- Implement secure administrator authentication through the authorization server's interactive login flow and standard OAuth2/OIDC endpoints. The initial scope covers enabled/disabled account status, login and logout interoperability, and the authorization data needed to issue tokens.
- Publish issuer discovery metadata and a JWKS endpoint; protect signing private keys and support a documented rotation procedure.
- Persist OAuth2 client registrations and authorization/consent state as needed by the selected server implementation; use versioned migrations for persistent schema changes.
- Define a registered confidential Backoffice BFF client for integration, without implementing that BFF in this issue. Redirect URIs, secrets and allowed grant types must be environment-specific and validated.
- Prefer standards-compliant authorization code exchange; do not introduce a browser-facing password grant or expose access/refresh tokens to browser JavaScript.

Account creation, enable/disable operations and entitlement assignment require administrative authorization. Public self-registration, customer login, password recovery and MFA are **not automatically included** in Issue #11; they require explicit scope decisions if needed for its acceptance criteria.

## Access-token contract

Issue #11 adopts JWT access tokens. The initial contract includes:

| Claim | Meaning | Validation / use |
| --- | --- | --- |
| `iss` | Identity issuer URL | Must match configured trusted issuer |
| `sub` | Stable opaque administrator ID | Identity key, never email or mutable username |
| `aud` | Intended resource-server audience | Ecommerce requires its configured audience |
| `iat` / `exp` | Issued-at / expiry timestamps | Reject expired or otherwise invalid tokens |
| `scope` | OAuth2 delegated scopes | Space-delimited standard OAuth2 scope string |
| `roles` | Assigned role identifiers | String array, e.g. `["SUPER_ADMIN"]` |
| `permissions` | Effective permission identifiers | String array, e.g. `["catalog:read"]` |

JWT example (illustrative; not a live token):

```json
{
  "iss": "https://identity.example.com",
  "sub": "b6a3f2d7-2fd7-48db-a2c9-f5b8314d9371",
  "aud": ["ecommerce-api"],
  "iat": 1793700000,
  "exp": 1793700600,
  "scope": "openid profile",
  "roles": ["CATALOG_MANAGER"],
  "permissions": ["catalog:read", "catalog:write"]
}
```

`scope` expresses OAuth2 client/delegation scope; `permissions` expresses administrator authorization. They must not be conflated. Identity resolves effective permissions from assigned roles when issuing a token. Ecommerce validates signature via JWKS, issuer, audience, expiry and relevant token constraints, then maps `permissions` to authorities and checks permissions on protected operations. Unrecognized or missing required permissions fail closed. Unauthenticated requests receive 401; authenticated requests lacking authorization receive 403.

The `profile` OIDC scope exposes the administrator's trimmed display name as standard `name` and the immutable login as `preferred_username` in the ID token and UserInfo. These are profile claims, not access-token authorization claims; UUID `sub` and access-token permissions/audiences are unchanged. The BFF exposes verified profile values as optional `displayName` and `username` fields in its browser session, so older sessions without them remain usable. Admin API requests may omit `displayName`; the normalized username supplies its fallback, truncated to 100 Unicode code points if needed, while the username retains its 190-character limit.

Access tokens support `ecommerce-api`, `identity-api` and `media-api` audiences from requested `ecommerce.api`, `identity.admin` and `media.api` scopes. They use RS256, a five-minute lifetime and permissions filtered to requested audiences. Refresh tokens rotate, have an eight-hour sliding lifetime and are tracked by Identity-owned families for replay detection. Ecommerce allows at most 30 seconds of clock skew. Keys come from an external JWK set with an explicit active `kid`; see the Identity README. JWT permissions are snapshots: role changes and account disable do not immediately invalidate previously issued resource-server tokens, even though disable revokes ongoing grants.

## Authorization model

Use role-based access control (RBAC) with roles grouping fine-grained permissions, per [ADR-0002](adr/0002-admin-authorization-rbac.md).

- Permission identifiers follow `<resource>:<action>` in lowercase, e.g. `catalog:read`, `catalog:write`, `order:read`. These are **illustrative**, not a promise that the corresponding APIs already exist.
- Roles are Identity-owned groupings of permissions. `SUPER_ADMIN` is the initial privileged bootstrap role; additional roles should be introduced only when actual endpoints and administrative workflows require them.
- Protect operations using effective permissions, not a broad `ADMIN` role check alone. Role names may be useful for administration and diagnostics, but are not the sole enforcement mechanism.
- [ADR-0004](adr/0004-multi-vendor-ownership-foundation.md) adds current resource ownership checks in Ecommerce, preserving RBAC and effective permissions. No Shop ownership lists in JWTs, Shop RBAC or generic ABAC engine. The [Shop authorization/provisioning policy](ecommerce-shop.md#authorization-and-provisioning) is canonical; the global SHOP_OWNER role alone is insufficient for Shop access.

## Initial administrator bootstrap

Production bootstrap is an explicit, one-time administrative CLI/command, not an automatically re-run startup seed.

1. An operator invokes the bootstrap command with securely provided credentials (interactive prompt or approved secret input; never committed or printed).
2. The command checks whether the initial administrator has already been provisioned, validates username, 1–100 Unicode-character display name and password, hashes the password with an appropriate adaptive password hashing algorithm, and creates an enabled administrator with `SUPER_ADMIN`. Display name is presentation metadata; login remains keyed by immutable username and UUID subject.
3. Repeated invocation must be safe: do not overwrite passwords or silently elevate an existing account. Fail with a clear non-sensitive result when bootstrap is already complete.
4. Restrict invocation to trusted operators and record a non-sensitive audit event.

A development/test-only opt-in seed is permissible with isolated configuration and no production default credentials. The implemented interactive `bootstrap-admin` command and signing/client setup are documented in the [Identity README](../../services/identity/README.md).

## Data ownership

| Owner | Data |
| --- | --- |
| Identity | Administrator identity IDs, usernames/emails and minimal security profile, credential hashes, account state, roles, permissions, role assignments, OAuth2 clients/authorizations/consents, signing-key references and security audit records |
| Ecommerce | Current catalog; approved Shop ownership and future Shop-owned business data; logical Identity UUID references for Owner and audit, never cross-DB access |
| Backoffice BFF | Browser-facing session state in Redis; OAuth2 client session/token management |

Each service owns its persistence schema and migrations. No direct cross-service table reads or shared mutable administrator database. Ecommerce relies on validated token claims for request-time authorization and may store `sub` as a stable actor reference; Identity is the source of truth for current roles and permissions.

## Contract and implementation responsibilities

- **Identity producer:** OAuth2/OIDC discovery, authorization/token/userinfo endpoints as applicable, JWKS, JWT claim semantics, administrator management and bootstrap behavior.
- **Ecommerce consumer:** trusted issuer/JWKS configuration, audience validation, claim-to-authority mapping, permission checks and consistent 401/403 behavior.
- **BFF consumer:** confidential-client registration, redirect URIs, OIDC login and TokenRelay interoperability, per ADR-0001.
- Implemented administrator management is in [`contracts/openapi/identity.yaml`](../../contracts/openapi/identity.yaml). Ecommerce exposes protected Category/Brand/Variant Option APIs in [`ecommerce.yaml`](../../contracts/openapi/ecommerce.yaml); its security probe remains test-only.
- **P2.5 extension, not yet delivered:** separate account/role provisioning, read-only picker, independent Ecommerce Owner eligibility verification and safe OAuth scope/client upgrades belong to #47. Follow the [canonical provisioning safeguards](ecommerce-shop.md#authorization-and-provisioning); no standalone Account Management UI in P2.5. The current Identity management chain validates issuer/time/audience and operation permissions; do not describe it as already enforcing a separate `identity.admin` scope gate. The delegated workflow must require suitable scopes/audiences without weakening existing privileged-write checks.

## Verification expectations

Test successful and failed administrator authentication, disabled-account behavior, password storage, bootstrap idempotency, role-to-permission resolution and token issuance. Exercise resource-server verification of signature/issuer/audience/expiry, missing token (401), insufficient permission (403), allowed permission (success) and relevant persistence migrations using appropriate integration tests. Tests should use generated test keys and credentials, never production secrets.

## Deferred design details

Token lifetime, refresh rotation, management endpoints and operator bootstrap are implemented and documented. Production key custody/rotation and deployment checks remain operational requirements. P2.5 implementation must verify actual registered-client allowlists, preserve existing roles during replace-all grants and document token renewal; it does not introduce machine authentication or a generic policy framework.

## References

- [ADR-0001 — Backoffice BFF](adr/0001-backoffice-bff-as-api-gateway.md)
- [ADR-0002 — Admin RBAC](adr/0002-admin-authorization-rbac.md)
- [Architecture overview](README.md)
- [Issue #11](https://github.com/XdpsX/ecommerce/issues/11)
- [Practical Identity reference](https://github.com/XdpsX/practical-identity)
