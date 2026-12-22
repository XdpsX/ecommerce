# Identity credential entry — approved Phase 5 foundation

Mode: Operate. Code-first visual reference; production remains service-local Thymeleaf. Visual authority: owner-approved prototype at e7ba36d and application DESIGN.md. PRODUCT.md owns authentication scope.

THESIS: Clear credential entry with visual continuity across the Backoffice-to-Identity redirect, preserving the service boundary.

FIRST VIEWPORT: Brand left, compact EN/VI and direct Light/Dark controls right. Wide screens pair the focused form with the owner-selected decorative Backoffice screenshot panel. At <=1000px hide the panel; at <=760px adapt header/heading spacing without losing form usability. No Backoffice sidebar/account controls.

STATES: Credential entry and localized authentication-error presentation are approved. The preview is not a model for real success, logout, expiry, retry, cookie/session or cross-origin preferences.

IMPLEMENTATION: Reproduce the approved language using existing service-owned template/assets; no React/shared runtime. Keep CSRF/OIDC and appropriate autocomplete. Package a safe fictional screenshot as a service-owned asset with provenance; do not depend on a live Backoffice page or temporary refactoring path. Review actual focus, control contrast, locale/return path and preference handoff before release. Do not implement those flows as part of design-context preparation.
