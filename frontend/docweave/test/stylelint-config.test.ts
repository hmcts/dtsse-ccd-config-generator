// Checks this package's stylelint.config.mjs: see ../../stylelint-config-test-suite.mjs.
import path from "node:path";
import { fileURLToPath } from "node:url";

import stylelint from "stylelint";

import { stylelintConfigSuite } from "../../stylelint-config-test-suite.mjs";

stylelintConfigSuite({
  stylelint,
  packageDir: path.resolve(path.dirname(fileURLToPath(import.meta.url)), ".."),
  allowsProseMirrorClasses: true,
});
