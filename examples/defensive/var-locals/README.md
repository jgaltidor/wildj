# `var` locals

**Rule V** (Phase 7c, [`docs/java8-guards.md`](../../../docs/java8-guards.md)): a `var` local, and the declarations that determine its initializer's type (or an enhanced `for`'s expression), keep their types. A `var` local's type isn't written, so it's never a rewrite target. In wildj, `InfluenceEdges.varLocals`; `Declarations` skips `var`.

**Defensive:** no rewrite near a `var` local is known to break. Without the rule, `field` and `local`'s parameter here are generalized and the code still compiles. The reason for the rule: the rewrite check assumes every declaration reached takes its own new type, while a `var` local takes its initializer's new type, which can differ (capture and its upward projection; a parameter's use-site type with `--bodies`). Phase 8 can drop or narrow it with an argument that it's safe.

**Source level:** Java 11. **Checked by** `Java8GuardsTest.varLocals`.
