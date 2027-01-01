---
paths:
  - "portal/frontend/**"
---
# Frontend rules

- Standalone components, signals for state, RxJS for HTTP, typed reactive forms. No NgRx, no second UI library.
- Separate `.ts`, `.html`, `.scss` and `.spec.ts` files. Pages compose; components have one job; services talk to the backend.
- `core`, `layout`, `shared` and `features/<admin|application|benchmark|reports>`, divided into `pages`, `components`, `services`, `models`
  and, where needed, `styles`, `utils` and `pipes`. Feature code stays in its feature. `shared` holds what two features use, and
  building blocks that know nothing of a feature and are used several times. A feature never imports another feature, and `core` and
  `shared` never import a feature.
- `~/` is `src/app/`. Import a neighbour with `./` or a single `../`, everything further away with `~/`. Order: packages, `~/`, `../`, `./`.
- `npm run lint` must report nothing. It checks the imports, the types and the accessibility of the templates. Switch a rule off only
  in `eslint.config.mjs`, with the reason.
- Look for an existing building block before writing one: `kronos-problem` for an error with its details, `kronos-json-summary` for a
  pasted JSON text, `kronos-message`, `kronos-status-indicator`; `PortalCall` for a button that sends something, `poll` and
  `followWorker` for asking again, `clock`, `count`, `decimal` and `whole` for numbers and times, `SessionService.current()` and
  `WorkloadsService.current()` for values that a page only shows. Tests answer a question of the page with `provideConfirmation`.
- Do not merge what only looks alike. Two texts or tables with different meanings stay apart.
- Styles that several components share are SCSS files in a `styles` folder, listed in their `styleUrls`. Only what is used everywhere,
  such as `.muted` and `.plain-link`, is global in `src/styles`.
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
- A setup step has sections, one open at a time, first the one with something left to do. A closed one shows a summary and its state.
- The forms show `window.day` and names such as "Vehicle ID" instead of JSON Pointers and placeholders, because participants should not
  have to learn the syntax of Kronos. A placeholder inside a longer text has its meaning beside it.
- Highlight only what needs a choice. A suggestion gives its reason behind "Why?" and is used only after "Accept".
- Show an error once: a short one beside the button, one with a list of reasons at the top of the page.
- Say of every setting whether it is required, recommended, a default, optional or only needed in some cases.
- Body text is readable and has enough contrast. Muted text is only for secondary information, and bold only for what matters.
- A status colour has one meaning everywhere and never stands without a word or an icon.
- Examples, request previews and results of real runs must never look alike. Each says what it is.
- Link to the matching section of the Integration Guide. Opening it and coming back must keep unsaved configuration.
- Check a meaningful change in a real desktop browser against the rebuilt portal, not only with unit tests.
