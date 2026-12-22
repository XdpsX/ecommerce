---
name: 'Commerce Backoffice'
description: 'Approved administrative working register; existing atoms and feature-owned compositions.'
colors:
  canvas: '#fff'
  canvas-dark: '#171a20'
  sidebar: '#f7f8fa'
  sidebar-dark: '#12151a'
  surface: '#f4f5f7'
  surface-dark: '#20242c'
  hover: '#ebedf1'
  hover-dark: '#2b313b'
  text: '#20242d'
  text-dark: '#edf0f5'
  muted: '#626b79'
  muted-dark: '#a2acbc'
  separator: '#e3e6eb'
  separator-dark: '#343b47'
  primary: '#245bdb'
  primary-dark: '#85aaff'
  primary-hover: '#194bbd'
  primary-hover-dark: '#a0bcff'
  on-primary: '#fff'
  on-primary-dark: '#111b30'
  selection: '#eaf0ff'
  selection-dark: '#233451'
  success: '#176447'
  success-dark: '#8bd5ad'
  success-ground: '#eaf6ef'
  success-ground-dark: '#1e352b'
  error: '#b42332'
  error-dark: '#ffabb3'
  error-ground: '#fff0f1'
  error-ground-dark: '#3c232b'
  warning: '#865413'
  warning-dark: '#eac384'
  warning-ground: '#fff6e6'
  warning-ground-dark: '#372e21'
typography:
  body:
    fontFamily: 'Geist, Arial, sans-serif'
    fontSize: '14px'
    fontWeight: 400
    lineHeight: 1.5
  label:
    fontFamily: 'Geist, Arial, sans-serif'
    fontSize: '13px'
    fontWeight: 550
    lineHeight: 1.5
  control:
    fontFamily: 'Geist, Arial, sans-serif'
    fontSize: '13px'
    fontWeight: 400
    lineHeight: 1.5
  supporting:
    fontFamily: 'Geist, Arial, sans-serif'
    fontSize: '12px'
    fontWeight: 400
    lineHeight: 1.5
  headline:
    fontFamily: 'Geist, Arial, sans-serif'
    fontSize: '28px'
    fontWeight: 650
    lineHeight: 1.25
    letterSpacing: '-0.025em'
  title:
    fontFamily: 'Geist, Arial, sans-serif'
    fontSize: '21px'
    fontWeight: 650
    lineHeight: 1.5
    letterSpacing: '-0.02em'
rounded:
  control: '6px'
  panel: '8px'
  overlay: '12px'
spacing:
  s4: '4px'
  s8: '8px'
  s12: '12px'
  s16: '16px'
  s20: '20px'
  s24: '24px'
  s32: '32px'
  s40: '40px'
components:
  button-primary:
    backgroundColor: '{colors.primary}'
    textColor: '{colors.on-primary}'
    typography: '{typography.label}'
    rounded: '{rounded.control}'
    padding: '7px 13px'
  button-primary-hover:
    backgroundColor: '{colors.primary-hover}'
  button-primary-dark:
    backgroundColor: '{colors.primary-dark}'
    textColor: '{colors.on-primary-dark}'
  button-outline:
    backgroundColor: '{colors.canvas}'
    textColor: '{colors.text}'
    typography: '{typography.label}'
    rounded: '{rounded.control}'
  input:
    backgroundColor: '{colors.canvas}'
    textColor: '{colors.text}'
    typography: '{typography.control}'
    rounded: '{rounded.control}'
    padding: '9px 11px'
    height: '40px'
    width: '100%'
  status-active:
    backgroundColor: '{colors.success-ground}'
    textColor: '{colors.success}'
    rounded: '5px'
    padding: '3px 7px'
---

# Design System: Commerce Backoffice

## Overview

**Creative North Star: "Operate register"**

Modern Minimal with Commerce Professional usability: a precise working register with neutral layered surfaces, one blue accent and balanced information density. Familiar controls and restrained borders keep administrative tasks clear.

Approved visual target extracted from the owner-approved Phase 5 prototype at e7ba36d and adopted incrementally through Phases 6.5 and 6.6. The prototype governs visual decisions; existing application code supplies functional contracts and reusable atoms. Cross-service authentication and accessibility acceptance remain open. This application-scoped record does not define Storefront. Product boundaries remain in [PRODUCT.md](PRODUCT.md).

**Key Characteristics:**

- Blue actions and selection; neutral working surfaces.
- One Vietnamese-capable sans-serif family and visible field labels.
- Explicit Light/Dark switching; no System mode.

## Colors

### Primary

Blue identifies primary actions, active navigation, selection and focus. Base frontmatter tokens are Light; matching -dark tokens are Dark. Map both to the same semantic CSS roles; do not derive Dark with filters or opacity. There is no secondary decorative accent.

### Neutral

Canvas, sidebar, secondary surface, hover, text, muted text and separator have separate roles. Status/error/warning colors supplement explicit localized text, never replace it. Sidecar tonal ramps are display previews, not additional approved implementation colors.

## Typography

Use self-hosted variable Geist with Latin and Vietnamese coverage, then Arial/sans-serif. The frontmatter records body, label, supporting, page-heading and editor-title roles. These are fixed sizes, not fluid display typography. At <=760px the page heading is 25px. Dates/counters use tabular numerals; supporting prose stays near 65ch. Keep names and Vietnamese diacritics readable when labels expand.

## Layout

Desktop shell: 232px sidebar, header minimum 72px, main content inset 40px and maximum width 1500px. At <=1100px use a 212px sidebar and 24px main inset; at >=1600px the main top inset and header horizontal inset become 48px. Header function search stays a disabled preview for future work; it is not the Brand filter.

Breadcrumbs belong inside page content above the title at all sizes. The account sits at the header's right on tablet/desktop. At <=760px navigation becomes a full-viewport-height scrolling sidebar with the account at its foot, main inset 27px/16px, and header search on a separate full-width row. The prototype review bar is not application chrome and must reserve no production space.

Filters use visible labels, aligned controls and explicit apply/clear actions: wide grid, two columns at <=1100px, one at <=512px. The table uses 72px rows and a minimum 800px width; narrow layouts scroll the table region, not the document. Keep updating actor/date reachable. The 600px right editor becomes full width at <=760px, with scrolling body and persistent header/actions. Preserve the functional context when adapting these compositions.

## Elevation & Depth

Flat surfaces use fine separators and tonal layering. Shadows belong to overlays, not ordinary working panels; exact shadow, backdrop and motion values are in the sidecar. Focus is a 3px primary outline with 3px offset. Editor entrance lasts 180ms with cubic-bezier(0.16, 1, 0.3, 1) and is removed for reduced motion. Existing component accessibility semantics take precedence over demo mechanics.

## Shapes

Use the frontmatter's control, panel and overlay radii. Necessary control boundaries use a 1px border: Light `#858B96`, Dark `#777F8B`, approved by the owner on 2026-12-11. Keep the quieter separator role for structural divisions. Avatars are circular. Select chevrons sit 12px from the right edge with 36px content clearance. Verify contrast against actual adjacent surfaces and states; these approved colors do not certify accessibility.

## Components

- **Reuse first:** existing Button, form inputs, SelectField, FieldLabel/FieldHelp, dialogs and DataTable where suitable. Apply approved visual roles while retaining keyboard, validation and recovery behavior; do not port the prototype controller or build a generic CRUD system.
- **Actions:** filled primary; bordered secondary/Clear; ghost only where context makes it clear. Pencil/trash row actions use matching controls, localized names including the record and tooltips. Destructive text uses error color.
- **Fields:** visible localized labels, red required marker, contextual question-mark help, inline errors and description count. Removing Optional text does not change field optionality. Brand create slug remains optional and edit slug required; do not promote Brand-specific validation into generic inputs.
- **Navigation:** expandable Categories List/Structure, current-location styling and page-level breadcrumbs. Do not invent children or destinations to fill the sidebar. Function search has no implementation authorization.
- **Feature compositions:** list/filter/audit cells, Brand metadata/logo editor, conflict comparison and uncertain-write recovery stay feature-owned. Status and visibility remain independent; actual eligibility, permissions and mutations follow application contracts.
- **Overlays:** clean backdrop dismissal closes; dirty backdrop/Escape asks before discarding; gestures starting inside do not dismiss. Help opens on hover/focus/click, escapes clipping, and Escape dismisses help before the editor. Mobile navigation must use explicit nonmodal semantics or an accessible sheet with focus containment, background isolation and restoration; the prototype overlay does not establish those semantics.
- **Adoption gates:** preserve/restore focus after sorting, pagination and language changes; the prototype's full DOM replacement loses it. Verify the approved necessary control-boundary treatment at 3:1 against actual adjacent surfaces; the separator is not a field boundary. Narrow-table action/scroll cues and mobile filter density need review in the affected composition. These findings do not silently change approved tokens or prototype layouts.
- **States:** loading, no-results, load error, denied/read-only, validation, conflict, uncertain result, Media unavailable and delete/discard confirmation are visual references. Sample-only Save/Delete/Upload/recovery is not production behavior. Existing lifecycle/security safeguards remain required by canonical engineering rules.

## Do's and Don'ts

- Do derive new screens from these approved roles and the retained prototype.
- Do reuse suitable existing application atoms and preserve their validation, keyboard and recovery behavior.
- Do verify both languages, both themes and narrow layouts in the affected implementation slice.
- Don't copy preview controls, fictional accounts, demo credentials or sample-only mutation behavior into production.
- Don't introduce business features or a shared cross-service frontend runtime to reproduce the visual language.
- Don't treat prototype evidence as authentication, authorization or accessibility certification.
