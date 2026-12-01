# PlaceWise interface

PlaceWise is a practical placement workspace for a college placement cell. The interface puts student records, recruiting criteria, and explained decisions first. The Java services remain the source of truth for every eligibility and ranking result.

## Visual direction

A light navigation rail, white working surfaces, a cool grey canvas, and an ink blue accent. The design uses space and typography to establish hierarchy, with fine borders rather than heavy shadows. Company initials identify records without inventing company logos. Blue highlights connect primary actions, active navigation, and eligible outcomes. Red identifies failed requirements and errors. Statuses always include explicit text.

No background textures, ornamental numbering, rotated stamps, decorative charts, or oversized display headings. Newsreader appears only in the small overview guidance panel; the working interface uses Archivo. All fonts and icons are local, so the demo needs no external network connection.

## Tokens

| Purpose | Value |
| --- | --- |
| Canvas | `#F4F6F9` |
| Surface | `#FFFFFF` |
| Primary text | `#1C2430` |
| Secondary text | `#626D7E` |
| Primary action | `#2E456D` |
| Primary hover | `#213653` |
| Accent background | `#E9EEF6` |
| Chart marks | `#7D91B0` |
| Focus ring | `#8B9FBF` |
| Error text | `#AD3F3A` |
| Surface border | `#DFE4EC` |
| Surface radius | 9–10px |
| Control radius | 6px |
| Standard control height | 40–42px |

## Layout and components

- The desktop rail is 248px wide, with grouped navigation, local storage information, and discoverable keyboard shortcuts. At 900px it becomes a horizontal, scrollable navigation bar. The active destination scrolls into view.
- A slim toolbar shows the current screen and date. Each screen has a concise title, description, and relevant actions.
- The overview shows four factual metrics, recruiting company shortlists, branch CGPA averages, and placement activity. An empty workspace offers sample data or CSV import. Nothing is populated with invented statistics.
- Student and company forms open in native modal side drawers with labelled inputs, browser validation, focus containment, Escape dismissal, and restored focus. Required fields and numeric bounds supplement the server's validation.
- Tables use clear headers, aligned numeric columns, light row dividers, and a contained horizontal scrollbar on narrow screens. Sorting retains accessible `aria-sort` values.
- Eligibility results separate eligible and ineligible records, with the exact unmet requirements written out. Status is always expressed in words as well as colour.
- The what-if simulator updates figures immediately and debounces server work. Older answers cannot replace newer results.
- Buttons show pending feedback and prevent repeat submissions. Errors stay visible until dismissed with an accessible close button. Failed screens have a retry action.
- Navigation discards responses for screens that have been left. Search and filtering accept only the latest response. Records selected on one screen remain selected on related screens.

## Motion and accessibility

Use short 150–200ms transitions for navigation, controls, drawers, and notifications. Do not stagger every data row. Respect `prefers-reduced-motion` throughout, including the loading indicators. Include visible keyboard focus, a skip link, labelled regions, accessible dialogs, and live notifications. The print stylesheet removes navigation and controls and keeps reports readable.

## Implementation

React components and CSS in `frontend/`, compiled with Vite and served by the existing Java HTTP server. The approved ink blue design is preserved. React hooks own screen state, request cancellation, forms, and dialogs. Components call the existing API; business rules stay in Java. The terminal application remains available. Node.js is used at build time only.
