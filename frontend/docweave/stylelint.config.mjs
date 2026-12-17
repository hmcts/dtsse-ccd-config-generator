// GOV.UK Frontend's own Stylelint rules: see ../govuk-frontend-stylelint.mjs.
import { govukFrontendStylelintConfig } from '../govuk-frontend-stylelint.mjs'

export default govukFrontendStylelintConfig({
  // GDS's loose hyphenated-BEM class pattern, plus the ProseMirror-* classes
  // that prosemirror-view puts in the editor DOM. Those are third-party names
  // this package cannot change.
  classPattern: [
    /^(?:[a-z][a-z0-9-_!]*|ProseMirror(?:-[a-z]+)*)$/,
    {
      message:
        'Class names may only contain [a-z0-9-_!] characters and must start with [a-z] (ProseMirror-* classes excepted)'
    }
  ]
})
