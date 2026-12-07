# Phase 5 Batch 1 prototype refinements

Status: owner authorized implementation on 2026-12-07, including Light/Dark only;
not final design-system approval. No commits or pushes authorized.

## Intent and approach

Apply the owner's fourteen review points to the existing standalone prototype.
Preserve the approved Operate / Modern Minimal / Commerce Professional direction.
Use existing Backoffice atoms and established interaction patterns as the reference
for controls and applicable sections, rather than treating the prototype's new
controls as replacements for working application components.

The owner selected reuse of current components/patterns. In this standalone
HTML/CSS/JavaScript prototype, reproduce their relevant appearance and behavior;
Phase 6 should reuse the actual React components after an affected-code audit.
Importing React/Base UI into the prototype would require application coupling or
additional infrastructure and conflicts with the standalone constraint. Rebuilding
the prototype or redesigning already satisfactory atoms is unnecessary.

## Requested refinements

| Feedback                | Prototype change                                                                                                                                                                                                                                                                                                                                                       |
| ----------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 1. Account placement    | Move the existing sample account information to the header's right side on tablet/desktop. Keep it in the navigation sidebar on mobile. Use the current AccountMenu's avatar/name composition as reference; no real account or logout behavior.                                                                                                                        |
| 2. Theme control        | Replace the theme select with one icon button that switches directly between Light and Dark, with no menu or System mode. Give it a localized accessible name describing the next action and preserve local preference storage. This owner correction supersedes the earlier Light/Dark/System requirement for Backoffice and Identity login.                          |
| 3. Selects and filters  | Follow SelectField/SelectTrigger padding, chevron inset and control sizing. Follow the existing Brand filter section's visible labels, aligned controls and responsive grid, retaining draft-versus-applied filtering. Keep native selects in the standalone prototype; do not reimplement Base UI.                                                                    |
| 4. Language spacing     | Use a compact language control with consistent text-to-chevron spacing; remove the excessive space between the separate globe, text and arrow. Retain full English/Vietnamese names.                                                                                                                                                                                   |
| 5. Row actions          | Use matching pencil and trash icon buttons with consistent sizing, localized accessible names including the brand, and tooltips. Preserve the delete-confirmation preview.                                                                                                                                                                                             |
| 6. Required marker      | Use the semantic error red for required asterisks, with the actual required attribute retained. Preserve optional-on-create / required-on-edit slug semantics already in the prototype.                                                                                                                                                                                |
| 7. Field help           | Put a question-mark help control alongside each Status and Visibility label, following FieldHelp's discoverability on hover, focus and click/tap. Move the existing independent-status/visibility and Active + Public explanation into that help; do not change the business rule. Escape dismisses help without also discarding the editor.                           |
| 8. Optional text        | Remove visible Optional labels. Keep fields optional where they already are optional.                                                                                                                                                                                                                                                                                  |
| 9. Description counter  | Replace the static 4,000-character note with a live count, for example 0/4000 chars (localized in Vietnamese), initialized from the draft and updated on typing/paste. Retain the existing description length limit; do not introduce different validation semantics.                                                                                                  |
| 10. Overlay interaction | Clicking the editor backdrop follows the existing close/cancel path: close a clean draft; show discard confirmation for a dirty draft. Clicking or dragging within the editor must not close it accidentally. Retain Escape handling, focus containment and recovery notices.                                                                                          |
| 11. Nested navigation   | Make Categories expandable with List and Structure children, following PrimaryNavigation. Other groups receive children only when supported by the actual route inventory. Do not invent extra destinations or build the deferred screens in this batch; unimplemented destinations remain visibly unavailable.                                                        |
| 12. Mobile breadcrumb   | Give the breadcrumb its own constrained row beneath the compact header controls on narrow screens. Long paths wrap without colliding with language/theme controls. Keep tablet/desktop header alignment and verify intermediate widths.                                                                                                                                |
| 13. Clear button        | Give Clear the existing outline-button treatment, consistent with other secondary actions. Retain its current filter-reset behavior.                                                                                                                                                                                                                                   |
| 14. Audit information   | Show localized date/time plus the sample updating actor together in the list's Updated column. Keep audit information reachable on narrow screens through the table's own horizontal scrolling, not document overflow. Use the existing updatedAt/updatedBy contract; do not invent an Identity lookup or display-name API. Sample actors remain explicitly fictional. |

Owner follow-up: move the breadcrumb out of the header and into page content,
immediately above the page heading at all viewport sizes. The header separator
sits above the breadcrumb. This supersedes item 12's original header-row proposal.

Further owner-approved refinements:

- Mobile sidebar fills the full viewport, including behind the review bar, and scrolls independently in short viewports.
- A disabled header field previews future Backoffice function search in the former breadcrumb space; no search behavior is implemented. Mobile uses a separate full-width header row, while page breadcrumbs remain in main content.
- Owner chose a decorative login panel using existing local Backoffice screenshots, matching Light/Dark, without AI imagery. It is hidden from assistive technology and at widths <=1000px so the credential form retains priority. Authentication behavior is unchanged.

The compact Updated cell is an
implementation proposal within the requested changes. No new business feature
is proposed. Identity login uses the same revised language/theme controls; it
does not gain Backoffice account information or navigation.

## Source evidence

- Header/account: `web/backoffice/src/app/layout/components/AppHeader.tsx` and
  `web/backoffice/src/features/auth/components/AccountMenu.tsx`.
- Control spacing: `web/backoffice/src/shared/components/ui/select.tsx`,
  `web/backoffice/src/shared/components/forms/SelectField.tsx`, and
  `web/backoffice/src/app/layout/components/LanguageSwitcher.tsx`.
- Filter section and existing list audit display:
  `web/backoffice/src/features/brands/pages/BrandListPage.tsx`.
- Required marker and help:
  `web/backoffice/src/shared/components/forms/FieldLabel.tsx`, `FieldHelp.tsx`,
  and `web/backoffice/src/features/brands/components/BrandFormDialog.tsx`.
- Categories List/Structure:
  `web/backoffice/src/app/layout/components/PrimaryNavigation.tsx`.
- Existing audit fields: `web/backoffice/src/shared/api/generated/model/brand.ts`
  contains createdAt, createdBy, updatedAt and updatedBy. The current Brand list
  renders updatedAt but does not render the actor; the proposal uses existing data.

## Scope and verification

Implementation changes only the existing prototype's HTML/CSS/JavaScript, its
README and affected browser captures. Update the temporary Phase 5 progress ledger
with actual verification and limitations. Keep this spec and the subsequent plan
under the repository's documented Superpowers locations.

No application edits, dependencies, API contracts, migrations, real mutations,
authentication implementation, final DESIGN.md, commits or pushes. Preserve the
unrelated `.serena/project.yml` change. Do not generate AI images; existing fonts,
authored interface icons and browser screenshots are sufficient.

Verify the requested controls and interactions in a real browser at desktop,
tablet and mobile widths, in English/Vietnamese and light/dark, including direct
theme switching and preference persistence. Check long breadcrumbs, select spacing, audit-cell reachability,
description counter, clean/dirty backdrop close, Escape/focus behavior, help
controls, nested navigation, filters and nonfunctional save/login boundaries.
Use a bounded visual pass and at most one correction/confirmation pass. Record
unavailable checks honestly; no application builds or automated E2E suite needed.
