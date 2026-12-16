# Secrets

SneakyUtils loads secrets from our self-hosted Infisical (`https://infisical.sneakyrp.com`, secret path `/MinecraftServer`) and hands them to other plugins, so they don't need `System.getenv`.

## For plugin authors

```java
Optional<String> user = SneakyUtils.getSecrets().get("SNEAKYTV_RELAY_USER");
```

- `get(name)` returns the value from the last good Infisical load, else the environment variable of that name, else empty. Call it from any thread.
- Handle empty. Infisical may be down at startup, or the first load may not have finished during your `onEnable` (it runs in the background right after SneakyUtils enables).
- Listen to `SecretsLoadedEvent` (main thread, fired after every successful load). `getChanged()` holds the names added, removed or changed since the previous load (every name on the first load); rebuild your client when a name you use is in it. The event never carries values.
- Local test servers: without credentials, `get` reads plain environment variables.
- `Secrets.lastLoaded()` and `Secrets.environment()` tell when and for which Infisical environment the last load ran.

## For ops

- Mount root: `/docker/pelican/mounts/infisical`. One read-only subfolder per Infisical environment slug, each holding a file `credentials` (for example `.../infisical/dev/credentials`). The folder name is the environment slug.
- `credentials` is `KEY=value` lines (blank lines and `#` lines skipped, no quoting) with `INFISICAL_CLIENT_ID`, `INFISICAL_CLIENT_SECRET` and `INFISICAL_PROJECT_ID`.
- One machine identity per environment, with read access to `/MinecraftServer` only.
- Exactly one folder with a `credentials` file per server. None means environment variables only (one info line in the log). More than one is a misconfiguration: one warning, nothing is loaded.
- Secrets load once at startup and on `/secrets refresh` (permission `sneakyutils.command.secrets`, op by default). There is no timer: run `/secrets refresh` after changing a secret. `/secrets` lists the loaded names and the last success, never values.
- Outage: the server always starts. A failed load keeps the last good secrets, logs one warning with a short reason, and logs one "loaded again" line when it works again.
