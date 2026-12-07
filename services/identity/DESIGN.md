---
name: "Commerce Identity Login"
description: "Approved credential-entry visual system; service-local implementation."
colors:
  canvas: "#fff"
  canvas-dark: "#171a20"
  sidebar: "#f7f8fa"
  sidebar-dark: "#12151a"
  surface: "#f4f5f7"
  surface-dark: "#20242c"
  hover: "#ebedf1"
  hover-dark: "#2b313b"
  text: "#20242d"
  text-dark: "#edf0f5"
  muted: "#626b79"
  muted-dark: "#a2acbc"
  separator: "#e3e6eb"
  separator-dark: "#343b47"
  primary: "#245bdb"
  primary-dark: "#85aaff"
  primary-hover: "#194bbd"
  primary-hover-dark: "#a0bcff"
  on-primary: "#fff"
  on-primary-dark: "#111b30"
  selection: "#eaf0ff"
  selection-dark: "#233451"
  error: "#b42332"
  error-dark: "#ffabb3"
  error-ground: "#fff0f1"
  error-ground-dark: "#3c232b"
typography:
  body:
    fontFamily: "Geist, Arial, sans-serif"
    fontSize: "14px"
    fontWeight: 400
    lineHeight: 1.5
  label:
    fontFamily: "Geist, Arial, sans-serif"
    fontSize: "13px"
    fontWeight: 550
    lineHeight: 1.5
  control:
    fontFamily: "Geist, Arial, sans-serif"
    fontSize: "13px"
    fontWeight: 400
    lineHeight: 1.5
  supporting:
    fontFamily: "Geist, Arial, sans-serif"
    fontSize: "12px"
    fontWeight: 400
    lineHeight: 1.5
  headline:
    fontFamily: "Geist, Arial, sans-serif"
    fontSize: "29px"
    fontWeight: 650
    lineHeight: 1.25
    letterSpacing: "-0.025em"
rounded:
  control: "6px"
  panel: "8px"
  overlay: "12px"
spacing:
  s4: "4px"
  s8: "8px"
  s12: "12px"
  s16: "16px"
  s20: "20px"
  s24: "24px"
  s32: "32px"
  s40: "40px"
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    typography: "{typography.label}"
    rounded: "{rounded.control}"
    padding: "7px 13px"
  button-primary-hover:
    backgroundColor: "{colors.primary-hover}"
  button-primary-dark:
    backgroundColor: "{colors.primary-dark}"
    textColor: "{colors.on-primary-dark}"
  button-outline:
    backgroundColor: "{colors.canvas}"
    textColor: "{colors.text}"
    typography: "{typography.label}"
    rounded: "{rounded.control}"
  input:
    backgroundColor: "{colors.canvas}"
    textColor: "{colors.text}"
    typography: "{typography.control}"
    rounded: "{rounded.control}"
    padding: "9px 11px"
    height: "40px"
    width: "100%"
  notice-error:
    backgroundColor: "{colors.error-ground}"
    textColor: "{colors.error}"
    rounded: "{rounded.control}"
    padding: "13px 14px"
---

# Design System: Commerce Identity Login

## Overview

**Creative North Star: "Operate register"**

A focused credential-entry surface in the same Modern Minimal / Commerce Professional visual language as Backoffice. The approved wide-screen composition pairs the form with a quiet screenshot panel; narrow screens prioritize the form.

Approved visual target extracted from the owner-approved Phase 5 prototype at e7ba36d; the Thymeleaf application has not been reconstructed. [PRODUCT.md](PRODUCT.md) owns authentication and service boundaries. Match [Backoffice's visual roles](../../web/backoffice/DESIGN.md), without introducing React or a shared frontend runtime here.

**Key Characteristics:**

- Blue actions and selection; neutral working surfaces.
- One Vietnamese-capable sans-serif family and visible field labels.
- Explicit Light/Dark switching; no System mode.

## Colors

### Primary

Use the same blue action/focus roles as Backoffice. Base tokens are Light; -dark tokens are Dark. One icon switches directly between explicit Light and Dark; System is intentionally excluded. Initial Light and saved explicit preference are the prototype reference; production preference transport across origins remains unselected.

### Neutral

Use canvas and neutral secondary surfaces to frame the credential task. Errors use error text/ground with an explicit localized message. The screenshot panel uses the sidebar neutral rather than becoming a second accent. Sidecar ramps are display previews, not new implementation colors.

## Typography

Self-hosted variable Geist includes Latin and Vietnamese subsets, with Arial/sans-serif fallback. Body and label roles match Backoffice. Login headline is 29px, weight 650, line-height 1.25 and tracking -0.025em; at <=760px it is 27px. Supporting copy stays compact and readable; allow Vietnamese expansion rather than shrinking labels.

## Layout

Wide composition: maximum 1280px, grid columns 1.35fr/1fr, 40px gap, 24px/40px outer padding. The form is at most 420px including 40px/24px/80px padding. Header padding is 28px/40px; brand left and compact language/theme controls right. Footer uses 22px padding.

At <=1000px hide the illustration panel and use one column with no outer grid padding. At <=760px header padding is 20px/18px with wrapping, form top/bottom padding becomes 35px/50px, and the Identity brand suffix is hidden. Let the page scroll; keep fields and submission reachable. Prototype review controls and their 52px/88px reserved space are not production layout.

The owner selected a decorative panel of fictional-data Backoffice screenshots: 28px inset, 24px caption-to-image gap, rounded neutral container and theme-matched image. It is hidden from assistive technology and below the wide-screen breakpoint. Prepare a service-owned static asset from the approved capture before implementation; do not make Identity load a live Backoffice page, share its runtime or depend on a temporary refactoring directory.

## Elevation & Depth

Keep the form and screenshot panel flat and quiet. Image-frame borders define the preview; no decorative animation competes with credential entry. Focus uses the same 3px primary outline/3px offset. Sidecar values record shared overlay vocabulary only where needed; the login does not inherit the Backoffice editor or sidebar.

## Shapes

Controls use the frontmatter's control radius and 1px separator border; image frame and panel use their established radii. Inputs remain full width, at least 40px high. Submit is full width and at least 42px high (44px on narrow screens). Language arrows retain a 12px right inset and 36px content clearance. Check non-text boundary contrast before production adoption.

## Components

- **Credential form:** explicit Username/Password labels, red required markers, a single blue submit action, and localized error feedback consistent with Backoffice. Preserve the real template's CSRF/OIDC/error semantics and appropriate autocomplete; the preview's autocomplete=off and sample error/password-clearing handler are not production specifications.
- **Preferences:** reuse the approved compact language control and icon-only Light/Dark presentation in service-local HTML/CSS. Do not assume localStorage, cookies or language/theme state is shared across origins. Safe locale/return-path and any theme handoff need separate implementation verification.
- **Error notice:** readable error text, semantic icon and localized actionable message; show only for a real server outcome. Static preview parameters do not model authentication success, session expiry, logout or redirect recovery.
- **Illustration:** decorative, local, theme-matched, fixed intrinsic image dimensions and no navigation. Keep the approved composition, with safe fictional captures and provenance. No new imagery dependency or AI generation is required.
- **Adoption gates:** necessary field boundaries need a separately reviewed accessible treatment; the prototype's separator contrast is insufficient. Restore preference-control focus after locale changes. The current two screenshots match theme only, so language-neutral or locale-matched imagery remains a minor implementation decision; keep the approved composition rather than redesigning the screen.
- **Boundary:** no Backoffice sidebar/account menu, frontend credential/token ownership, registration, password reset or invented business flows. Automatic authorization/retry/logout UX remains a Phase 6 task, not implemented by these design records.

## Do's and Don'ts

- Do derive new screens from these approved roles and the retained prototype.
- Do reuse suitable existing application atoms and preserve their validation, keyboard and recovery behavior.
- Do verify both languages, both themes and narrow layouts in the affected implementation slice.
- Don't copy preview controls, fictional accounts, demo credentials or sample-only mutation behavior into production.
- Don't introduce business features or a shared cross-service frontend runtime to reproduce the visual language.
- Don't treat prototype evidence as authentication, authorization or accessibility certification.
