# Branching and Review

## Default branch

`main` is protected. Nobody pushes directly to it. Every change arrives through a
pull request.

## Branch names

Use a short-lived branch per change:

| Prefix | Use for |
| ------ | ------- |
| `feat/` | New behaviour |
| `fix/` | Bug fixes |
| `test/` | Test-only changes |
| `docs/` | Documentation and contract text |
| `refactor/` | Internal restructuring without behaviour change |
| `chore/` | Build, tooling, dependency updates |
| `ci/` | Workflow changes |

Use lowercase words separated by hyphens, for example `feat/reservation-repository`
or `docs/error-codes`. Keep the branch focused on one topic and delete it after the
merge.

## Commit messages

Follow Conventional Commits:

```
<type>(<scope>): <summary>
```

Types: `feat`, `fix`, `test`, `docs`, `refactor`, `chore`, `build`, `ci`.
Scope is the module or area, for example `domain`, `service`, `cli`, `contract`.
Write the summary in the imperative mood, lowercase, and keep the first line under
72 characters.

Examples:

```
feat(domain): reject reservations longer than eight hours
fix(service): return the unified error body for missing tokens
docs(contract): document idempotent cancellation
```

A commit should contain one logical change. Do not mix formatting, refactoring and
behaviour changes in the same commit unless they cannot be separated.

## Pull requests

- Open the pull request against `main`.
- Fill in what changed, why, and how it was verified.
- At least one other team member must approve the pull request.
- The author never merges their own pull request. Another member merges it.
- All CI checks must pass. A red build blocks the merge.
- Resolve review comments before merging; do not merge with open questions.
- Merge with a merge commit (Create a merge commit) so each pull request stays a
  visible unit on `main`.
- Update `docs/api.md` and `contract/openapi.yaml` together when the contract
  changes.
- Keep pull requests small enough to review in one sitting.

## Review checklist

- The change matches the agreed contract and module boundaries.
- New behaviour has tests; the tests fail without the change.
- No secrets, credentials or local paths are committed.
- The build is reproducible: dependency changes come with updated lock files and the
  version catalog.
- Public API and error responses remain consistent with the contract.

Contribution notes use GitHub handles and contain no student IDs, real names or course identifiers.
