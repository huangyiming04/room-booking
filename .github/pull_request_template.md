## What changed

Describe the behaviour, files or documents that changed. Keep it short.

## Why

Explain the problem this solves and why this approach was chosen.

## How verified

Paste the commands and their output. A green CI link alone is not enough.

```bash
./gradlew clean build
```

```text
<paste the relevant output here>
```

Add any manual checks, for example a request against a running service.

## Risk and rollback

- Risk:
- Rollback:

## Checklist

- [ ] Tests added or updated for the new behaviour
- [ ] `./gradlew clean build` passes locally
- [ ] Documentation updated when behaviour or the contract changed
- [ ] `PROJECT_LOG.md` updated when a decision or scope changed
- [ ] `docs/api.md` and `contract/openapi.yaml` updated together if the contract changed
- [ ] No secrets, local paths or generated build output committed
- [ ] Another team member reviewed the change
