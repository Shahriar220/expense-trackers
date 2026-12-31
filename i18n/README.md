# Languages

Both apps share these files, so a text is translated once.

- `bn.json`, `ar.json`, `hi.json`, `ur.json`, `es.json`: screen text. The key is the English text in the
  code; `{0}`, `{1}` mark where values go, and may move in the sentence. A text that depends on a count is
  an object with the language's plural forms (`one`, `few`, `many`, `other`…).
- `quick-words.json`: words that voice input, quick entries and Hisab understand in any language
  ("yesterday", "salary", what counts as groceries). English words are in `quickEntry.ts` and `Resolve.kt`.

In code, wrap text in `t('…')` (web) or `tr("…")` (Android), or `tn` / `trn` with a count. Text that has
no translation shows in English, and the web test `i18n.test.ts` lists it: it checks both apps.

To add a language, add its JSON file, then its row in `web/src/core/i18n.ts` (`LANGUAGES`), its import in
`web/src/state/language.ts`, and its row in `app/.../util/I18n.kt` (`Language`).
