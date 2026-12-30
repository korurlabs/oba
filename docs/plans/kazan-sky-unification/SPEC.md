# Spec: Kazan on the shared sky look, and dark mode in every sky app

## 1. Summary

Feature `kazan-sky-unification`. Roles: every user of the Oba web apps (Kazan, Otak, Kalkan, Ulak, Account, Skills). Mobile is out of scope.

Kazan imports the sky stylesheet but overrides it with about 700 lines of its own look in `frontend/apps/kazan/app/globals.css`: square corners, corner-bracket frames, a 16px grid on floating panels, mono grid labels and chips, and its own local primitives in `frontend/apps/kazan/components/ui/`. The other apps follow sky. Dark mode exists only in Kazan: the other apps force the light theme.

User decisions (2026-12-19):

1. The shared look is sky's. Kazan drops its overrides and looks like Otak and Kalkan: rounded corners, white glass dropdowns and dialogs, no grid or corner brackets outside the menu panel.
2. Dark mode moves from Kazan into sky, so every sky app gets Kazan's dark palette and the Dark mode switch in the account menu.
3. The page grid and the page canvas colour of Kazan are already gone (PR #413).

Success: Kazan and Kalkan look the same apart from their content, in light and dark mode; every web app's account menu has a working Dark mode switch that follows the user's `theme` preference across apps; `globals.css` of Kazan holds only Kazan-specific rules (breakpoints, calendar, Kazan-only tokens).

Out of scope: new design tokens, changes to the sky light palette, Kazan mobile.

## 2. User stories and acceptance criteria

```text
As a user of any Oba web app, I want a Dark mode switch in the account menu, so that every app follows my theme.
- [ ] Otak, Kalkan, Ulak, Account and Skills show the Dark mode switch; turning it on saves `theme: "dark"` (PUT /users/me) and then applies it.
- [ ] A theme chosen in one app (or in Account's Appearance card) is applied in every other app on its next load.
- [ ] A failed save keeps the current theme and shows the toast "Could not save your theme".
- [ ] Dark pages, menu panel, menus, dialogs, tables, inputs and toasts are readable (WCAG AA text contrast) in every app.

As a Kazan user, I want Kazan to look like the other apps, so that Oba feels like one product.
- [ ] Buttons, inputs, dialogs, menus, popovers, tooltips and tables in Kazan have sky's corners, borders and shadows.
- [ ] No grid and no corner brackets on any Kazan surface other than the menu panel.
- [ ] Page headings, empty states and panels use the sky components the other apps use.
- [ ] Boards, the ticket dialog, chat and the Field page keep their layout and behaviour.
```

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| Sky stylesheet, light tokens and menu panel | existing | `frontend/packages/ui/sky/styles.css` |
| Kazan dark tokens `:root.dark`, `.dark body`, dark scrollbar, `.dark [data-slot="sidebar"]` | existing, moves to sky | `frontend/apps/kazan/app/globals.css` (end of file) |
| Kazan unlayered sky overrides (`--radius: 0px`, floating surface grid, control, input, table rules) | existing, deleted | `frontend/apps/kazan/app/globals.css`, block starting `:root {` after `@layer utilities` |
| `.kazan-grid-*`, `.kazan-card` component classes | existing, replaced then deleted | `frontend/apps/kazan/app/globals.css` `@layer components` |
| `useDarkMode`, `DarkMode` | existing, moves | `frontend/apps/kazan/hooks/use-dark-mode.ts` and its test |
| `useDarkMode` in shared | new | `frontend/packages/shared/src/features/users/hooks/use-dark-mode.ts`, beside `use-update-user-preferences.ts`, which it calls |
| `ProfileDropdown` `darkMode` prop | existing | `frontend/packages/shared/src/components/app-header/profile-dropdown.tsx:43` |
| `ThemeProvider forcedTheme="light"` | existing, prop removed | `frontend/apps/{otak,kalkan,ulak,account}/providers/index.tsx` |
| Skills providers (no theme provider, light toaster) | existing | `frontend/apps/skills/app/providers.tsx` |
| `useAccountSessionSync` (applies the stored theme) | existing | `frontend/packages/shared/src/features/users/hooks/use-account-session-sync.ts` |
| Shared messages `common` | existing | `frontend/packages/shared/src/locales/{en,nl,tr}.json` |
| App shells passing `ProfileDropdown` | existing | `apps/otak/components/layout/app-shell.tsx:104`, `apps/kalkan/components/layout/kalkan-app-shell.tsx:87`, `apps/ulak/components/layout/ulak-shell.tsx:80`, `apps/account/components/layout/account-shell.tsx:59`, `apps/skills/components/layout/app-shell.tsx:73` |
| Sky page parts | existing | `frontend/packages/ui/sky/{page-heading,page-states,card,badge,button,dialog,dropdown-menu,popover,tooltip,tabs,separator,info-tip}.tsx` |
| Kazan local page parts | existing, replaced | `frontend/apps/kazan/components/ui/{page-header,empty-state}.tsx` |

## 4. Technical design

### 4.1 Domain

Frontend only: `packages/ui/sky`, `packages/shared` and the six web apps. No backend change: the `theme` preference already exists on `PUT /users/me`.

### 4.2 to 4.5

Not applicable (no data model, migration, API or service change).

### 4.6 Client

**Dark mode (PRs 1 and 2).** The dark tokens move unchanged into `sky/styles.css`, unlayered as now, with the Kazan-only `--kazan-grid-*` dark values left in Kazan until those classes go. `useDarkMode` moves to shared and reads `common.themeSaveError`, added to the shared messages (en "Could not save your theme", nl "Je thema kon niet worden opgeslagen", tr "Temanız kaydedilemedi"). Kazan keeps its own copy: the message merge is shallow and Kazan's `common` replaces the shared one. The sky glass panel, the sky `Badge` state variants and the filter popover's search field get dark colours. Each shell passes `darkMode={useDarkMode()}` to `ProfileDropdown`. `forcedTheme="light"` is removed, so the shared `ThemeProvider` default (`system`, class attribute) applies and `useAccountSessionSync` sets the stored theme. Skills gets the shared `ThemeProvider`, calls `useAccountSessionSync` (or its own sync where its identity gate differs) and drops `theme="light"` from its `Toaster`. Each app's own hard-coded light colours (for example `bg-white`, `text-black`, hex values in its `globals.css`) are switched to tokens where they break dark mode.

**Kazan overrides (PR 3).** Delete the unlayered override block; shared primitives then render sky's geometry. Floating surfaces lose their grid and brackets.

**Page parts (PR 4).** `PageHeader` call sites (14 imports) move to sky `PageHeading`; `EmptyState` call sites (24 imports) to sky `page-states`. Both Kazan files are deleted.

**Panels (PRs 5 and 6).** `kazan-grid-frame` (17 files) and `kazan-card` (7) become sky `Card`; `kazan-grid-heading` and `kazan-grid-label` (37 files) become the section heading style of sky pages (as in Otak's detail sections); `kazan-grid-chip` and `kazan-grid-number` become sky `Badge`; `kazan-grid-divider` becomes sky `Separator`. The classes are then deleted.

**Primitives (PRs 7 and after).** Kazan's local `button`, `dialog`, `dropdown-menu`, `popover`, `tooltip`, `tabs`, `badge`, `separator`, `card` and `info-tip` are replaced by the sky files of the same name, one or two per PR, after comparing their props; a prop Kazan needs that sky lacks is added to sky first. `board-dot`, `user-avatar`, `form-fields`, `date-picker`, `calendar` and the form controls without a sky counterpart stay.

## 5. Access control

Not applicable. The theme preference is the signed-in user's own, written through the existing `PUT /users/me`.

## 6. Integration points

`next-themes` through the shared `ThemeProvider`; the user preferences of `GET/PUT /users/me`; Account's Appearance card (`apps/account/features/settings/components/appearance-card.tsx`) writes the same preference.

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs unit | Est. lines | PR |
|---|---|---|---|---|---|---|---|
| 1 | coding-engineer | frontend | Dark tokens into sky; `useDarkMode` and its test to shared; shared `themeSaveError` | `packages/ui/sky/styles.css`, `apps/kazan/app/globals.css`, `packages/shared/src/features/users/hooks/use-dark-mode*.ts*`, shared locales, Kazan shell, test and locales | none | 250 | 1 |
| 2 | coding-engineer | frontend | Otak, Kalkan, Ulak, Account: drop `forcedTheme`, pass `darkMode`, fix dark breakage | the four `providers/index.tsx` and shells, their `globals.css` | 1 | 200 | 1 |
| 3 | coding-engineer | frontend | Skills: theme provider, theme sync, `darkMode`, toaster | `apps/skills/app/providers.tsx`, `apps/skills/components/layout/app-shell.tsx` and test | 1 | 150 | 2 |
| 4 | coding-engineer | frontend | Kazan drops the unlayered sky overrides | `apps/kazan/app/globals.css` | 1 | 300 | 3 |
| 5 | coding-engineer | frontend | Page headings and empty states on sky | Kazan `PageHeader` and `EmptyState` call sites | 4 | 500 | 4 |
| 6 | coding-engineer | frontend | Panels and cards on sky `Card` | `kazan-grid-frame`, `kazan-card` call sites | 4 | 450 | 5 |
| 7 | coding-engineer | frontend | Headings, labels, chips, numbers, dividers on sky | remaining `kazan-grid-*` call sites, `globals.css` | 6 | 550 | 6 |
| 8 | coding-engineer | frontend | Local primitives replaced by sky, one or two per PR | `apps/kazan/components/ui/*` and their imports | 7 | up to 600 each | 7+ |

Each implementation unit is followed by `feature-code-reviewer`; units 2 and 4 to 8 also need light and dark screenshots.

## 8. Testing

- Shared: the moved `useDarkMode` test (save then apply, failure keeps the theme and toasts, ignored while saving).
- Each shell test that renders the account menu asserts the Dark mode switch is present.
- Kazan tests that query by class or by a removed component are updated; behaviour tests stay unchanged.
- Commands: `bun run typecheck`, `bun run lint`, `bun run build` in `frontend`; `bunx vitest run` (or the package's test script) in `packages/shared`, `packages/ui` and every touched app.
- Manual: in each app, toggle Dark mode and check the home page, a list, a dialog, a menu and a toast; reload another app and check that it opens dark. In Kazan, compare Field, Tickets, a board, the ticket dialog and chat with the same Kalkan surfaces.

## 9. Non-functional requirements

Text contrast at WCAG AA in both themes. No layout shift on boards or the ticket dialog beyond the corner and border changes.

## 10. Open questions and risks

- Apps that never ran dark may hold hard-coded light colours; unit 2 can grow past its estimate and then splits per app.
- Replacing Kazan primitives can change spacing on dense pages; each primitive PR gets a screenshot check.
- Assumption: Skills' users are Oba users with `userPreferences.theme`; it calls `PUT /users/me` already. If its identity gate makes the shared sync unusable, unit 3 adds a Skills-local sync.

## Revisions

- 2026-12-19: Kazan's menu was made 92% of the sky size (#415) with a Kazan-only stylesheet block. To keep one menu for every app, unit 4 moves that scaling into `packages/ui/sky` (`--sky-sidebar-scale` in `styles.css`, `SIDEBAR_SCALE` and the scaled `SIDEBAR_WIDTH` in `sidebar.tsx`), so every sky app's desktop menu is drawn at 92%; Kazan's resizable width reads the sky constants.
- 2026-12-19: `kazan-grid-divider` became a plain `border-t` on the section it divides instead of sky `Separator`, so the divided sections keep their markup and no extra element is added; the look is the same hairline.
- 2026-12-19: the small primitives (separator, card, info tip, tabs, tooltip, popover, badge) moved in one pull request, one commit each, because together they stayed well under the size limit; dropdown menu and dialog follow in one, and button, with the most call sites, alone.
