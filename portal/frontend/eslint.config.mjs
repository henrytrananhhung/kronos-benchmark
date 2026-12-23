import angular from 'angular-eslint';
import { defineConfig } from 'eslint/config';
import tseslint from 'typescript-eslint';

const FEATURES = ['admin', 'application', 'benchmark', 'reports'];

/** Relative imports reach a neighbour at most. The published contract is outside of src/app and has no alias. */
const FAR = {
  regex: String.raw`^(\.\./){2,}(?!(\.\./)*contract/)`,
  message: 'Use "~/", which is src/app, for everything further away than "../".',
};
const forbid = (areas, message) => ({ regex: `^~/(${areas})(/|$)`, message });
const imports = (...patterns) => ({
  'no-restricted-imports': ['error', { patterns: [FAR, ...patterns] }],
});

export default defineConfig(
  {
    files: ['src/**/*.ts'],
    extends: [tseslint.configs.recommendedTypeChecked, angular.configs.tsRecommended],
    processor: angular.processInlineTemplates,
    languageOptions: {
      parserOptions: { projectService: true, tsconfigRootDir: import.meta.dirname },
    },
    linterOptions: { reportUnusedDisableDirectives: 'error' },
    rules: {
      ...imports(),
      'no-duplicate-imports': 'error',
      'sort-imports': ['error', { ignoreCase: true, ignoreDeclarationSort: true }],
      eqeqeq: ['error', 'always', { null: 'ignore' }],
      // A name that starts with "_" says that a value is left out on purpose.
      '@typescript-eslint/no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_', ignoreRestSiblings: true },
      ],
      // Values of a pasted answer or an opened configuration are shown as they are.
      '@typescript-eslint/no-base-to-string': ['error', { ignoredTypeNames: ['JsonObject'] }],
      // Angular's Validators are static methods that never use "this".
      '@typescript-eslint/unbound-method': ['error', { ignoreStatic: true }],
      '@angular-eslint/component-selector': [
        'error',
        { type: 'element', prefix: 'kronos', style: 'kebab-case' },
      ],
      '@angular-eslint/directive-selector': [
        'error',
        { type: 'attribute', prefix: 'kronos', style: 'camelCase' },
      ],
    },
  },
  // What the areas may use: features use core and shared, but never each other.
  {
    files: ['src/app/core/**/*.ts', 'src/app/shared/**/*.ts'],
    rules: imports(forbid('features|layout', 'core and shared never depend on a feature.')),
  },
  ...FEATURES.map((feature) => ({
    files: [`src/app/features/${feature}/**/*.ts`],
    rules: imports(
      forbid(`features/(?!${feature}/)[^/]+|layout`, 'Move what two features use to shared.'),
    ),
  })),
  {
    files: ['src/**/*.html'],
    extends: [angular.configs.templateRecommended, angular.configs.templateAccessibility],
    // "== null" means null or undefined, as in the TypeScript files.
    rules: { '@angular-eslint/template/eqeqeq': ['error', { allowNullOrUndefined: true }] },
  },
);
