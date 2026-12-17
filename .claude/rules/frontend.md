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
- Texts, colours and properties of the business operations are in `shared/models/operations.ts`. Ask for a property such as
  `hasBoard` instead of comparing a name, and loop with `OPERATIONS` or `operationsIn(mix)` instead of naming all three.
- Never show sample data as if it were a real result.
- The guide and the setup show the published contract examples that the backend serves. Never copy an example into a template.
- Angular drops whitespace between two elements on separate lines. Use `&ngsp;` where a space has to stay.

## Usability

- Desktop is the primary target. Do not optimise for phones or redesign the mapping tables without a request.
- Every step says what it is for, what you need, what your application must do, when it is finished and what comes next.
- Use the same word for the same thing in the setup, the guide and the documents.
- Say of every setting whether it is required, recommended, a default, optional or only needed in some cases.
- Body text is readable and has enough contrast. Muted text is only for secondary information, and bold only for what matters.
- A status colour has one meaning everywhere and never stands without a word or an icon.
- Examples, request previews and results of real runs must never look alike. Each says what it is.
- Link to the matching section of the Integration Guide. Opening it and coming back must keep unsaved configuration.
- Check a meaningful change in a real desktop browser against the rebuilt portal, not only with unit tests.
