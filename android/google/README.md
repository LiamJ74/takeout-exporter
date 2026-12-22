# :google

Pure-JVM Google Takeout protocol module (no Android imports). All Google URLs, regexes and payloads live ONLY here (rule 3).

API: `parseManage`, `decideExportAction`, `parseArchive`, `partDownloadUrl`, `buildCreateRequest`, `isCreateAccepted`, `planDownload`.

## Android execution-adapter contract (to implement in `:app`)

`:google` does no I/O. The `:app` adapter must:

1. **Sign-in**: WebView Google sign-in; "signed in" = `CookieManager` holds session cookies `SID` / `__Secure-1PSID`. The sign-in page is the ONLY Google page the user sees.
2. **Tokens**: from a brief Takeout page load, read `at` (`WIZ_global_data.SNlM0e`), `f.sid` (`FdrFJe`), `bl` (`cfb2h`) into `CreateTokens`.
3. **HTTP** (`HttpURLConnection`, header `Cookie = CookieManager.getCookie(url)` + WebView User-Agent):
   - GET `https://takeout.google.com/manage?hl=en` -> `parseManage`
   - GET `https://takeout.google.com/manage/archive/<jobId>?hl=en` -> `parseArchive`
   - POST `buildCreateRequest(...)` (adapter adds Cookie + UA) -> check with `isCreateAccepted`
   - Polling via rpcid `jODH4c` is optional; re-reading the manage page also works.
   - Read path: `planDownload(manageHtml) { jobId -> fetch archive html or null }` returns the ordered part URLs.
4. **Download**: stream each `partDownloadUrl` to a temp file, feed it to `:engine`'s `runPipeline`.
5. **MUST at bring-up**: re-capture on-device and pin the exact `f.req` inner-array tail (currently a reconstruction).
