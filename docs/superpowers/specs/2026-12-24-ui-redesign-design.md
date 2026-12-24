# UI redesign: modern minimalism and data visualization — Design

Approved from mockups on 2026-12-24.

## Intent
The web and mobile apps use library defaults and do not look like one product. Office users and
supervisors need to see what needs attention; floor users need large, obvious actions.

## Goals
- One Surya Boga Nusantara look on web and mobile.
- Calm, minimal screens: white and soft grey, thin borders, space, sentence case.
- Charts that answer a question at a glance, with the same numbers available as a table.

## Non-goals
Business-rule changes, new permissions, global record search, shift display, export buttons
(the last three appeared in mockups as decoration and are not part of this work).

## Anti-goals
- Status colour used as decoration, or status shown by colour alone.
- A chart that shows invented or partial data without saying so.
- A screen the user could reach before that they can no longer reach.

## Approaches
1. Theme only (colours, fonts): quick, leaves the long menu and empty home page.
2. **Theme, menu, home dashboards, then screen by screen (chosen).** Each part ships on its own.
3. Replace MUI: a rewrite for no user benefit.

## Visual language
| Token | Light | Dark | Use |
|---|---|---|---|
| Navy (primary) | #0f2547 | #9dbcf0 | text, main buttons |
| Gold (accent) | #e5a52d | #f2bd55 | brand mark, selected menu item only |
| Page / surface | #f7f8fa / #ffffff | #0d1421 / #151e2e | backgrounds |
| Border | #e4e7ec | #263247 | 1px, instead of shadows |
| Chart series | #1f5a96 | #6ea8e8 | one series; grey for plan and target |

Green, amber and red mean status only, always with a text label.
Buttons are sentence case. Corner radius 10px. Numbers use tabular figures.

## Parts, in delivery order
1. **Web theme and shell.** Theme above applied through MUI defaults. White top bar with brand.
   Menu with an icon per group, groups that fold (the current page's group starts open), a
   "Find a page" box, and a slide-in menu on narrow screens.
2. **Web home dashboard.** "Needs attention" counts and list; OEE by line, downtime by cause,
   cold room temperature (backend endpoints exist) and output against plan (needs a summary
   endpoint). Charts with MUI X Charts (free edition). Each section hidden without permission.
3. **Module charts.** Process readings against limits, rejects by cause, stock by days to expiry,
   load against capacity, cost variance by cause, lot genealogy diagram.
4. **Mobile.** Same colours and name, a large Scan button, tile grid by job, progress bars on work orders.

## Chart rules
One axis per chart. One hue per series. A limit or target is a labelled line. Tooltips on hover,
a table view, and both themes checked.

## Left to the builder
Spacing, icon choice, empty and loading states.
