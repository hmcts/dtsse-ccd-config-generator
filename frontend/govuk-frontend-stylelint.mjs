// Stylelint rules from GOV.UK Frontend's own config, at the version the
// frontend packages peer on (govuk-frontend v6.6.0):
// https://github.com/alphagov/govuk-frontend/blob/v6.6.0/stylelint.config.js
//
// The code govuk-frontend ships is the standard we write CSS to, so its rules
// (property order, custom property pattern, Sass rules) are copied as they are.
// When the govuk-frontend peer is bumped, diff its stylelint.config.js and
// bring this file into step.
//
// Temporary deviation (CFTD-144): Stylelint 18 and a fork of
// stylelint-config-gds. govuk-frontend v6.6.0 runs Stylelint 16 with
// stylelint-config-gds 2.0.0, and the published stylelint-config-gds (3.0.0)
// stops at Stylelint 17. Until GDS publish a release for Stylelint 18, each
// package installs the fork at a pinned commit:
//
//   npm install --save-dev stylelint@18 "github:Nooshu/stylelint-config-gds#576dd54aa40fb0ba47123851dae5cad296de32d1"
//
// The fork is upstream stylelint-config-gds with Stylelint 18 support: it
// depends on stylelint-config-standard 41 and stylelint-config-standard-scss 18,
// drops declaration-block-single-line-max-declarations (removed in Stylelint
// 18), and needs the .js extension in extends paths. Once GDS release it,
// swap the github: dependency for the npm version in both packages. Nothing
// else here should need to change.
//
// One change of shape, not of rules: govuk-frontend has only Sass sources, so
// it applies stylelint-config-gds/scss to everything. Our packages also ship
// plain .css, where Sass rules such as scss/comment-no-loud would demand
// comments CSS cannot parse. Plain CSS therefore takes stylelint-config-gds/css.js,
// Sass takes stylelint-config-gds/scss.js, and both take govuk-frontend's own rules.
//
// Left out: govuk-frontend's postcss-markdown overrides for its own docs, and
// the ignore globs for its repository layout.
//
// Each package's stylelint.config.mjs builds its config from this file. Plugins
// and extends resolve from that package's node_modules.
//
// classPattern replaces the GDS class name pattern in both syntaxes. The Sass
// config turns off the core selector-class-pattern and uses
// scss/selector-class-pattern in its place, so the Sass override does the same
// with classPattern. Otherwise the CSS rule would carry on in .scss files too.
// stylelint-config-test-suite.mjs checks that each package's config behaves.

/** @param {{ classPattern?: unknown[] }} [options] */
export function govukFrontendStylelintConfig({ classPattern } = {}) {
  /** @type {import('stylelint').Config} */
  return {
    extends: 'stylelint-config-gds/css.js',
    ignoreFiles: ['**/dist/**', '**/build/**', '**/coverage/**', '**/node_modules/**'],
    plugins: ['stylelint-order'],
    rules: {
      'custom-property-pattern': [
        '^_?([a-z][a-z0-9]*)(-[a-z0-9]+)*$',
        {
          message: (name) =>
            `Expected custom property name "${name}" to be kebab-case, possibly starting with an \`_\` if it is private`
        }
      ],
      /**
       * GOV.UK Frontend has a specific ordering pattern
       * that should be applied to rules
       *
       * https://github.com/hudochenkov/stylelint-order/blob/master/rules/properties-order/README.md
       */
      'order/properties-order': [
        [
          {
            properties: ['content', 'content-visibility', 'quotes']
          },
          {
            // Box-sizing - Allow here until global is decided
            properties: ['box-sizing']
          },
          {
            properties: ['display', 'visibility']
          },
          {
            properties: [
              'position',
              'isolation',
              'z-index',
              'top',
              'right',
              'bottom',
              'left'
            ]
          },
          {
            properties: [
              'flex',
              'flex-basis',
              'flex-direction',
              'flex-flow',
              'flex-grow',
              'flex-shrink',
              'flex-wrap',
              'align-content',
              'align-items',
              'align-self',
              'justify-content',
              'order',

              'grid',
              'grid-area',
              'grid-auto-columns',
              'grid-auto-flow',
              'grid-auto-rows',
              'grid-column',
              'grid-column-end',
              'grid-column-start',
              'grid-row',
              'grid-row-end',
              'grid-row-start',
              'grid-template',
              'grid-template-areas',
              'grid-template-columns',
              'grid-template-rows',

              'columns',
              'column-count',
              'column-fill',
              'column-gap',
              'column-rule',
              'column-rule-color',
              'column-rule-style',
              'column-rule-width',
              'column-span',
              'column-width',
              'row-gap'
            ]
          },
          {
            properties: [
              'width',
              'min-width',
              'max-width',
              'height',
              'min-height',
              'max-height',

              'margin',
              'margin-top',
              'margin-right',
              'margin-bottom',
              'margin-left',

              'padding',
              'padding-top',
              'padding-right',
              'padding-bottom',
              'padding-left'
            ]
          },
          {
            properties: [
              'float',
              'clear',
              'overflow',
              'overflow-x',
              'overflow-y',
              'scroll-padding-top'
            ]
          },
          {
            properties: ['clip', 'clip-path', 'zoom', 'resize']
          },
          {
            properties: [
              'table-layout',
              'empty-cells',
              'caption-side',
              'border-spacing',
              'border-collapse'
            ]
          },
          {
            properties: [
              'list-style',
              'list-style-position',
              'list-style-type',
              'list-style-image'
            ]
          },
          {
            properties: ['transform', 'transition', 'animation']
          },
          {
            properties: [
              'border',
              'border-top',
              'border-right',
              'border-bottom',
              'border-left',

              'border-width',
              'border-top-width',
              'border-right-width',
              'border-bottom-width',
              'border-left-width',

              'border-style',
              'border-top-style',
              'border-right-style',
              'border-bottom-style',
              'border-left-style',

              'border-radius',
              'border-top-left-radius',
              'border-top-right-radius',
              'border-bottom-left-radius',
              'border-bottom-right-radius',

              'border-color',
              'border-top-color',
              'border-right-color',
              'border-bottom-color',
              'border-left-color',

              'border-image',

              'outline',
              'outline-color',
              'outline-offset',
              'outline-style',
              'outline-width'
            ]
          },
          {
            properties: ['pointer-events', 'opacity']
          },
          {
            // Color has been moved to ensure it appears before background
            properties: [
              'color',
              'background',
              'background-color',
              'background-image',
              'background-repeat',
              'background-position',
              'background-size',
              'box-decoration-break',
              'box-shadow',
              'fill',

              'mask',
              'mask-border',
              'mask-border-mode',
              'mask-border-outset',
              'mask-border-repeat',
              'mask-border-slice',
              'mask-border-source',
              'mask-border-width',
              'mask-clip',
              'mask-composite',
              'mask-image',
              'mask-mode',
              'mask-origin',
              'mask-repeat',
              'mask-position',
              'mask-size',
              'mask-type'
            ]
          },
          {
            properties: [
              'font',
              'font-family',
              'font-size',
              'font-style',
              'font-variant',
              'font-variant-numeric',
              'font-weight',
              'font-emphasize',
              'font-display',
              'src',

              'letter-spacing',
              'line-height',
              'word-spacing',

              'text-align',
              'text-align-last',
              'text-decoration',
              'text-decoration-line',
              'text-decoration-thickness',
              'text-decoration-skip-ink',
              'text-decoration-skip',
              'text-underline-offset',
              'text-indent',
              'text-justify',
              'text-overflow',
              'text-overflow-ellipsis',
              'text-overflow-mode',
              'text-rendering',
              'text-outline',
              'text-shadow',
              'text-size-adjust',
              'text-transform',
              'text-wrap',
              'word-wrap',
              'word-break',
              'overflow-wrap',

              'text-emphasis',

              'vertical-align',
              'white-space',
              'word-spacing',
              'hyphens',
              'user-select',
              'forced-color-adjust'
            ]
          },
          {
            properties: [
              'cursor',
              'appearance',
              '-webkit-appearance',
              'touch-action'
            ]
          }
        ]
      ],
      ...(classPattern && { 'selector-class-pattern': classPattern })
    },
    overrides: [
      {
        customSyntax: 'postcss-scss',
        files: ['**/*.scss'],
        extends: 'stylelint-config-gds/scss.js',
        rules: {
          'scss/function-disallowed-list': ['if'],
          'scss/no-global-function-names': true,
          ...(classPattern && {
            'selector-class-pattern': null,
            'scss/selector-class-pattern': classPattern
          })
        }
      }
    ]
  }
}
