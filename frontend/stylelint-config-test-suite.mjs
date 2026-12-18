// Behaviour tests for a package's stylelint.config.mjs, shared by every
// package under frontend/. Each package runs them from its own test script,
// passing the Stylelint it has installed, so extends and plugins resolve from
// that package's node_modules just as `npm run lint:css` does.
//
// They lint small snippets as if they were files in the package, which loads
// the package's real config, and check that:
// - the config and everything it extends load on this Stylelint without
//   invalid options or deprecation warnings, for .css and .scss
// - stylelint-config-gds's CSS rules apply to .css, and its Sass rules to .scss
// - govuk-frontend's own rules (property order, custom property names, the
//   Sass rules) apply to both
// - the package's class name pattern applies to both syntaxes
//
// See govuk-frontend-stylelint.mjs for why the config is shaped as it is.

import assert from 'node:assert/strict'
import path from 'node:path'
import { describe, it } from 'node:test'

/**
 * @param {object} options
 * @param {typeof import('stylelint').default} options.stylelint The package's Stylelint
 * @param {string} options.packageDir The package root, where stylelint.config.mjs is
 * @param {boolean} options.allowsProseMirrorClasses Whether the package's class pattern allows ProseMirror-* classes
 */
export function stylelintConfigSuite({ stylelint, packageDir, allowsProseMirrorClasses }) {
  /**
   * @param {string} code
   * @param {'css' | 'scss'} extension
   */
  async function lint(code, extension) {
    const { results } = await stylelint.lint({
      code,
      codeFilename: path.join(packageDir, 'src', `stylelint-config-test.${extension}`),
      cwd: packageDir
    })
    assert.equal(results.length, 1)
    const [result] = results
    assert.ok(result)
    assert.ok(!result.ignored, 'the test file should not be ignored')
    return result
  }

  /**
   * @param {string} code
   * @param {'css' | 'scss'} extension
   */
  async function ruleNames(code, extension) {
    const result = await lint(code, extension)
    return result.warnings.map(({ rule }) => rule)
  }

  /**
   * @param {string} code
   * @param {'css' | 'scss'} extension
   */
  async function assertClean(code, extension) {
    const result = await lint(code, extension)
    assert.deepEqual(result.warnings, [])
    assert.deepEqual(result.invalidOptionWarnings, [])
    assert.deepEqual(result.deprecations, [])
    assert.deepEqual(result.parseErrors, [])
  }

  const goodCss = `:root {
  --brand-colour: #1d70b8;
}

.app-panel {
  display: block;
  margin: 0;
  color: #0b0c0c;
  background-color: #ffffff;
}
`

  const goodScss = `@use "sass:math";

$app-spacing: 10px;

// A Sass comment
@mixin app-spacing($multiplier) {
  margin: math.div($app-spacing, 2) * $multiplier;
}

.app-panel {
  @include app-spacing(2);

  display: block;
  color: #0b0c0c;

  &__title {
    font-weight: 700;
  }
}
`

  describe(`stylelint config for ${path.basename(packageDir)}`, () => {
    describe('loads', () => {
      it('lints good CSS with no warnings, invalid options or deprecations', async () => {
        await assertClean(goodCss, 'css')
      })

      it('lints good Sass with no warnings, invalid options or deprecations', async () => {
        await assertClean(goodScss, 'scss')
      })
    })

    describe('CSS', () => {
      it("applies stylelint-config-gds's CSS rules", async () => {
        const rules = await ruleNames('.app-panel {\n  color: red;\n}\n', 'css')
        assert.deepEqual(rules, ['color-named'])
      })

      it("applies govuk-frontend's property order", async () => {
        const rules = await ruleNames('.app-panel {\n  color: #0b0c0c;\n  display: block;\n}\n', 'css')
        assert.deepEqual(rules, ['order/properties-order'])
      })

      it("applies govuk-frontend's custom property pattern", async () => {
        const rules = await ruleNames(':root {\n  --brandColour: #1d70b8;\n}\n', 'css')
        assert.deepEqual(rules, ['custom-property-pattern'])
      })

      it('does not apply Sass rules', async () => {
        await assertClean('/* A CSS comment */\n.app-panel {\n  display: block;\n}\n', 'css')
      })
    })

    describe('Sass', () => {
      it("applies stylelint-config-gds's Sass rules", async () => {
        const rules = await ruleNames('/* A loud comment */\n.app-panel {\n  display: block;\n}\n', 'scss')
        assert.deepEqual(rules, ['scss/comment-no-loud'])
      })

      it("applies stylelint-config-gds's CSS rules", async () => {
        const rules = await ruleNames('.app-panel {\n  color: red;\n}\n', 'scss')
        assert.deepEqual(rules, ['color-named'])
      })

      it("applies govuk-frontend's property order", async () => {
        const rules = await ruleNames('.app-panel {\n  color: #0b0c0c;\n  display: block;\n}\n', 'scss')
        assert.deepEqual(rules, ['order/properties-order'])
      })

      it("applies govuk-frontend's Sass rules", async () => {
        const rules = await ruleNames(
          '$app-wide: true;\n\n.app-panel {\n  width: if($app-wide, 100%, 50%);\n}\n',
          'scss'
        )
        assert.ok(rules.includes('scss/function-disallowed-list'), `got ${rules.join(', ')}`)
      })
    })

    describe('class names', () => {
      for (const extension of /** @type {const} */ (['css', 'scss'])) {
        it(`rejects class names that break the pattern in .${extension}`, async () => {
          const rules = await ruleNames('.AppPanel {\n  display: block;\n}\n', extension)
          assert.equal(rules.length, 1)
          assert.match(rules[0] ?? '', /(^|\/)selector-class-pattern$/)
        })

        it(`${allowsProseMirrorClasses ? 'allows' : 'rejects'} ProseMirror-* classes in .${extension}`, async () => {
          const code = '.ProseMirror-focused {\n  display: block;\n}\n'
          if (allowsProseMirrorClasses) {
            await assertClean(code, extension)
          } else {
            const rules = await ruleNames(code, extension)
            assert.equal(rules.length, 1)
            assert.match(rules[0] ?? '', /(^|\/)selector-class-pattern$/)
          }
        })
      }
    })
  })
}
