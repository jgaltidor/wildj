# no-rule-needed

Java 9–17 features near which wildj needs no rule: sealed classes and interfaces (with a record and a `non-sealed` class in the hierarchy), local enums and interfaces, text blocks, a diamond with an anonymous class, and private interface methods. All 14 declarations are generalized, in both modes, and the result compiles with javac 21 (`docs/java12-guards.md`, "How the rules were found").

**Test:** `Java12GuardsTest.noRuleNeeded`.
