## Summary
Briefly describe what this PR changes and which `:vasdk-*` / `:valdevra-android-studio-sdk` module(s) are affected.

## Checklist
- [ ] Zero external / `androidx.*` / third-party runtime dependencies introduced in any SDK module (`com.valdevra.vas.*`)
- [ ] `./gradlew assembleRelease -x :app:packageRelease vasdkVerifyArchitecture vasdkAnalyzeCapabilities` passes cleanly (`< 512 KB` budget, `unused=[]`, `undeclared=[]`)
- [ ] All unit & Robolectric tests pass across all 19 projects + `publishToMavenLocal`
- [ ] Documentation (`README.md`, `CHANGELOG.md`, `PROGRESS.md`, `docs/`) updated if applicable
