import globals from "globals";

export default [
  {
    files: ["**/*.js"],
    linterOptions: { noInlineConfig: true, reportUnusedDisableDirectives: "off" },
    languageOptions: {
      ecmaVersion: "latest",
      sourceType: "module",
      globals: { ...globals.browser, ...globals.node },
    },
    rules: {
      "no-undef": "error",
      "no-unused-vars": "warn",
      "no-unreachable": "error",
      "no-dupe-keys": "error",
      "no-cond-assign": "error",
      "no-empty": "warn",
      "eqeqeq": "warn",
      "complexity": ["warn", { max: 10 }],
      "max-lines-per-function": ["warn", { max: 40 }],
      "max-depth": ["warn", 4],
      "max-params": ["warn", 4],
    },
  },
];
