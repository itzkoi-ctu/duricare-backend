# Java conventions for incremental backend cleanup

Status: C0-v1 review candidate under the HUMAN-approved architecture-cleanup direction. C1 applies the compatible rules below only to its changed files. Repository instructions remain unchanged; this document does not silently override AGENTS.md or SKILL.md.

## Names and organization

- Class, interface, record and enum names use UpperCamelCase; methods and variables use lowerCamelCase; constants use UPPER_SNAKE_CASE. Names explain responsibility in their package context.
- New package names use lowercase. The existing `ctu.project.DuriCare` root is an explicit compatibility exception until the separately reviewed package migration. C1 remains in the existing package so scan paths and FQCN bindings stay stable.
- Existing service abstractions retain `I<Name>Service` as required by SKILL.md. Existing responsibility-based ports such as PublicationVectorPort remain valid. Removing the I-prefix requires an explicit naming-policy decision and a dedicated rename diff; it is not a Java syntax correction.
- DTO names describe the operation and role: requests, responses, snapshots and internal values are distinct. Do not rename public JSON keys, routes, database fields, tool names, enum values or canonical version markers to match Java names.
- Prefer responsibility names such as ExceptionHandler, Worker, Repository, Mapper, Policy and Adapter where that is the actual role. The suffix alone does not establish a design pattern.

## Source layout

- Four spaces; no tabs, trailing whitespace, wildcard imports or multiple unrelated statements on one line in changed production code. Keep braces on control flow, including early exits.
- Aim for at most120 columns in changed Java. Preserve exact string/SQL/prompt contents: split Java expressions rather than alter runtime bytes. A deliberate source-literal exception must be documented, not hidden in a formatter pass.
- Import groups: JDK, external dependencies (Jakarta then third-party), project, then static imports. Separate these groups with a blank line when present. Prefer normal imports over project FQCNs inside method bodies unless a name collision requires qualification.
- Use short local names only for short, obvious iteration scopes. Use descriptive names for dependencies, identities, command state and transaction results.
- Methods express one coherent responsibility. Extract when responsibilities change independently, not merely to meet an arbitrary line-count quota.

## Object model and boundaries

- Controllers own HTTP adaptation and return DTOs; they do not invoke controller helpers as a reusable business contract. Application services coordinate use cases; persistence adapters own SQL/row mapping; domain/value types own stable invariants where useful.
- Prefer immutable records/value types for fixed internal contracts and DTOs. Use Map/JSON at genuinely dynamic boundaries; convert fixed business data to typed values before it spreads through the application.
- Prefer constructor injection and private final dependencies. Use composition and narrow contracts where they support independent implementations, module boundaries or meaningful tests. Do not add an interface, abstract class or inheritance hierarchy merely to label the code OOP.
- Hibernate entity method policy must account for transient IDs, proxies, detached instances and hashed collections. Avoid `@Data` on new entities. C1 intentionally migrates only Farm and Zone, not every legacy entity.
- C1's AbstractJpaEntity is an unmapped Java method-policy superclass with no fields. It shares only Long-ID identity behavior between Farm/Zone; it is not a mapped domain superclass or a new persistence hierarchy.
- Stable hash behavior uses concrete persistent type rather than generated ID. This causes same-type hash collisions and is not a performance optimization; avoid relying on it for very large in-memory entity sets. Equality is not proof of row existence or authorization.

## Compatibility and review

- API/JSON/schema/role/farm scope, tool registry, provider dispatch budget, current-source gates, retry rules, receipts and transaction timing remain explicit compatibility boundaries.
- Preserve runtime strings and canonical hash inputs byte for byte. Source movement must inventory reflection, scan paths, resource selectors and source-bound tests before changing package names.
- A behavior-preserving refactor has its own diff and tests. An intentional bug fix, such as entity equality, states its behavior delta and affected callers separately.
- Each change reports exact source/base, full diff, named checks and limits. Historical passing suites do not certify new source or architecture.
- No new formatter/linter/dependency/plugin is installed or enabled in C1. The task-local check covers only the changed Java files; global automated enforcement is a later reviewed step.
