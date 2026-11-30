// ESLint flat config for the Kazan mobile app. It spreads eslint-config-expo,
// not @oba/eslint-config, whose presets target Next.js and the DOM.
//
// Empty and inert catches are errors (no silent failures):
//   - `no-empty` with `allowEmptyCatch: false` flags `catch {}` with no body;
//   - `@typescript-eslint/no-unused-vars` with `caughtErrors: "all"` flags a
//     catch that never reads its error.
const expoConfig = require("eslint-config-expo/flat");

module.exports = [
  ...expoConfig,
  {
    rules: {
      "no-empty": ["error", { allowEmptyCatch: false }],
    },
  },
  {
    // eslint-config-expo 58 brings eslint-plugin-react-hooks 7, whose
    // recommended set adds the React Compiler rules below as errors. The app
    // does not run the React Compiler, and the code they flag (refs read
    // during render, state set in effects) works as written today, so they
    // warn until that code is reworked and tested on devices; rewriting it in
    // the same change as an SDK upgrade would hide which of the two broke a
    // screen.
    rules: {
      "react-hooks/refs": "warn",
      "react-hooks/immutability": "warn",
      "react-hooks/set-state-in-effect": "warn",
      "react-hooks/preserve-manual-memoization": "warn",
    },
  },
  {
    files: ["**/*.ts", "**/*.tsx", "**/*.d.ts"],
    rules: {
      "@typescript-eslint/no-unused-vars": [
        "error",
        {
          vars: "all",
          args: "none",
          ignoreRestSiblings: true,
          caughtErrors: "all",
          caughtErrorsIgnorePattern: "^_",
        },
      ],
    },
  },
  {
    // The import resolver reads expo-notifications' compiled declarations, in
    // which it misses the exported enums AndroidImportance and
    // IosAuthorizationStatus. tsc still checks every member used here.
    files: ["lib/push.ts"],
    rules: {
      "import/namespace": "off",
    },
  },
  {
    // A Node build helper, loaded by metro.config.js and preloaded into
    // NativeWind's Tailwind child process; never part of the app bundle.
    files: ["tailwind-v3-resolve.js"],
    languageOptions: {
      globals: { __dirname: "readonly", require: "readonly", module: "writable" },
    },
  },
  {
    ignores: ["node_modules/**", ".expo/**", "dist/**", "ios/**", "android/**"],
  },
];
