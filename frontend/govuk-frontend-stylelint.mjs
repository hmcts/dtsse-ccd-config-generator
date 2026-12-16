// Stylelint rules from GOV.UK Frontend's own config, at the version the
// frontend packages peer on (govuk-frontend v6.6.0):
// https://github.com/alphagov/govuk-frontend/blob/v6.6.0/stylelint.config.js
//
// The code govuk-frontend ships is the standard we write CSS to, so its config,
// plugin and package versions are copied as they are, not taken from the
// published stylelint-config-gds alone. When the govuk-frontend peer is bumped,
// diff its stylelint.config.js and the stylelint* versions in its
// package-lock.json, and bring this file and each package's pinned
// devDependencies and overrides into step.
//
// One change of shape, not of rules: govuk-frontend has only Sass sources, so
// it applies stylelint-config-gds/scss to everything. Our packages also ship
// plain .css, where Sass rules such as scss/comment-no-loud would demand
// comments CSS cannot parse. Plain CSS therefore takes stylelint-config-gds/css,
// Sass takes stylelint-config-gds/scss, and both take govuk-frontend's own rules.
//
// Left out: govuk-frontend's postcss-markdown overrides for its own docs, and
// the ignore globs for its repository layout.
//
// Each package's stylelint.config.mjs builds its config from this file. Plugins
// and extends resolve from that package's node_modules.

/** @param {{ classPattern?: unknown[] }} [options] */
export function govukFrontendStylelintConfig({ classPattern } = {}) {
  /** @type {import('stylelint').Config} */
  return {
    extends: 'stylelint-config-gds/css',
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
        extends: 'stylelint-config-gds/scss',
        rules: {
          'scss/function-disallowed-list': ['if'],
          'scss/no-global-function-names': true
        }
      }
    ]
  }
}
