export default [{
  files: ["**/*.js", "**/*.mjs"],
  languageOptions: {
    ecmaVersion: "latest",
    sourceType: "module"
  },
  rules: {
    "no-debugger": "error",
    "no-unreachable": "error",
    "no-dupe-keys": "error",
    "no-duplicate-imports": "error",
    "no-unexpected-multiline": "error",
    "no-unsafe-finally": "error",
    "no-fallthrough": "error",
    "valid-typeof": "error",
    "no-constant-condition": ["error", { checkLoops: false }],
    "no-cond-assign": ["error", "always"]
  }
}];
