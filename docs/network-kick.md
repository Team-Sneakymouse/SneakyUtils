# Network kick

A kick on the dev server disconnects the player from the whole network and shows them the kick's reason (Rob,
2026-12-30). Without this, Velocity takes the kick for a lost server and moves the player to the fallback, live.

`NetworkKicks` watches `PlayerKickEvent` and asks the proxy to disconnect the player (`KickPlayerRaw` on
`bungeecord:main`). The kick itself is never cancelled. The request travels over the player's own connection ahead of
the server's disconnect, so the proxy handles it first; if it can't be sent, the ordinary kick is what's left.

| What happens | Result on dev |
| --- | --- |
| `/kick`, a ban, an IP ban, a kick by a plugin (`KICK_COMMAND`, `BANNED`, `IP_BANNED`, `PLUGIN`) | off the network |
| Time-out, idling, spam, a refused resource pack and every other cause | moved to the fallback, as before |
| The server stops, restarts or crashes | moved to the fallback, and SneakyReconnect brings them back, as before |

- **Only on dev.** Servers are told apart by `ServerUtil.getServerId()` (`P_SERVER_NAME`), which is `dev-main` there.
  On any other server, or without a name, nothing is registered.
- **Needs the proxy setting** `bungee-plugin-message-channel = true` in `velocity.toml`. The log says so once when the
  proxy offers the channel ("The proxy takes kick requests"), and warns at a kick when it doesn't.

## Players who are still connecting

Somebody in the configuration phase (SneakyChildProtection's age question) fires no `PlayerKickEvent` and can't carry a
message. Ask over somebody else's connection, then disconnect them here as well, a moment later:

```kotlin
NetworkKick.ask(name, reason)   // false: nobody online to carry it, the proxy has no channel, or not the dev server
```

A plugin that wants to send somebody to the fallback on purpose shouldn't kick them; that now disconnects them.
