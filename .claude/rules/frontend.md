---
paths:
  - "portal/frontend/**"
---
# Frontend rules

- Standalone components, signals for state, RxJS for HTTP, typed reactive forms. No NgRx, no second UI library.
- Separate `.ts`, `.html`, `.scss` and `.spec.ts` files. Pages compose; components have one job; services talk to the backend.
- Feature code stays in `features/<name>`. Move something to `shared` only when two features use it.
- Angular Material for controls, Tailwind for layout and spacing, SCSS for the theme and rare exceptions.
  Tailwind's Preflight reset is left out on purpose because it changes Material components.
- Never repeat Java logic for templates, validation or verdicts in TypeScript. Ask the backend.
- Never show sample data as if it were a real result.
- The guide and the setup show the published contract examples that the backend serves. Never copy an example into a template.
- Angular drops whitespace between two elements on separate lines. Use `&ngsp;` where a space has to stay.
