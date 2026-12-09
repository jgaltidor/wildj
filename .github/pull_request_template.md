## Summary



## Checks

- [ ] CI passes (both jobs: `test`, and `libraries`, the paper's libraries). For a change to the analysis, `./gradlew build libraryTest` also passed locally, with `JDK7_RT` and `JDK8_HOME` set. Markdown-only changes skip the jobs, and the required `ci` check passes.
- [ ] `CHANGELOG.md` `[Unreleased]` updated, if the change is notable.
