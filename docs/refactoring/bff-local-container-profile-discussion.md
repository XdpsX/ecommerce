# BFF local/container configuration: discussion note

**Status:** Open question. No configuration decision is made here.

## Question to discuss

Can the Backoffice BFF use one application configuration for both IDE/CLI runs and local Docker Compose runs, following YAS's hostname approach, or does this project need a separate `local-container` profile?

This note is separate from the Phase 6.4 review. Revisit the question after that review.

## Current project setup

- `application.yaml` uses `localhost` as the default Identity issuer and BFF public origin.
- `application-local.yaml` is for running the BFF on the host. It imports the root `.env`, uses the browser-facing `localhost:3000` origin, and disables Secure cookies for local HTTP.
- Compose runs the BFF with `local-container`. `application-local-container.yaml` sets the internal Identity URI to `http://identity:9000` and disables Secure cookies.
- `LocalContainerOAuthConfiguration` keeps the public issuer and browser redirect while directing token, JWKS and userinfo calls to the Compose Identity hostname.

The current split exists because the public issuer/browser origin use `localhost`, while a container must call Identity through Docker DNS (`identity`). Inside a container, `localhost` means that container itself.

## YAS reference observed

YAS's Backoffice BFF `application.yaml` uses `http://identity/realms/Yas` as its issuer and `redis` as its Redis host. Its README asks developers to map `identity` to `127.0.0.1` in the host's `hosts` file. Compose publishes port 80 through Nginx and port 6379 for Redis, while containers resolve service names on the Compose network.

That hostname setup lets the host and containers use the same Identity name. For a host-run BFF, Redis still needs to resolve to the published host port, for example through a property override to `localhost` or a corresponding hosts entry. The YAS example is evidence of a simpler configuration option, not proof that this project's issuer, redirects or registration can be changed without impact.

- [YAS Backoffice BFF application.yaml](https://github.com/nashtech-garage/yas/blob/main/backoffice-bff/src/main/resources/application.yaml)
- [YAS README](https://github.com/nashtech-garage/yas)
- [YAS Docker Compose](https://github.com/nashtech-garage/yas/blob/main/docker-compose.yml)

## Questions for the review

1. Can this project adopt one canonical Identity hostname that resolves both from the host and from Compose, while preserving the intended public issuer and browser callback behavior?
2. What changes would that require to Identity issuer configuration, existing OAuth client registrations, redirect/logout URLs, token validation, and local host mappings?
3. Can the host-run path use environment/property overrides for Redis and downstream services without adding another application profile or custom OAuth registration bean?
4. Does that reduction justify changing the currently working local setup, or is the separate profile/configuration the smallest clear solution for the current public/internal URL split?

Do not remove the profile or change issuer/authentication behavior until these questions are answered and compatibility impacts are understood.
