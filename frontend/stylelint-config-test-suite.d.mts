// Types for stylelint-config-test-suite.mjs, for packages that test in TypeScript.
import type stylelint from 'stylelint'

export function stylelintConfigSuite(options: {
  stylelint: typeof stylelint
  packageDir: string
  allowsProseMirrorClasses: boolean
}): void
