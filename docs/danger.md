# Danger Mode gate

Danger Mode (Rob, 2026-12-17) is a switch each character has, off by default, changed in the More menu. A character in
Danger Mode can do the things we count as dangerous or destructive, and risks dying for good when it dies.
`com.sneakyutils.danger.Danger` is the shared check, here in SneakyUtils so every plugin can call it without a new
dependency.

## Gating an action

```kotlin
if (!Danger.allow(player, "shoot guns")) return
```

- `Danger.allow(player, action)`: true in Danger Mode or with the bypass node. Otherwise false, and the player is told
  "You can only <action> in Danger Mode" by the owner's notice (a SneakyHud popup; never chat or the action bar), at
  most once every 3 seconds (`NOTICE_GAP_MS`), so a held trigger doesn't spam. Write `action` to finish that sentence.
- `Danger.isAllowed(player)`: the same answer without the notice.
- `Danger.isOn(player)`: only the switch of the character being played. The bypass node doesn't count here: use this
  for rules that are about the mode itself (the death roll), not for gates.
- Main thread only.

Gate the player's own act (the click, the throw). Don't gate what a mob, turret or NPC does.

## Bypass

`sneakyutils.danger.bypass` (`Danger.BYPASS`), `default: false`: operators don't have it. An account with LuckPerms
`*` does; set the node to `false` on it to take it away.

## The owner

One plugin owns the switch and registers a `Danger.Source` on enable (`Danger.source(null)` on disable): `isOn`
answers for the character being played, `refuse` shows the notice. That is SneakyHoldover's `DangerMode` rule, which
keeps the switch as the per-character SneakyVariables player setting `sneakyholdover:danger`. While no source is
registered, `isOn` is false and `allow` lets everything through, so a server without the owner plays as before.

## Gated so far

| Action | Plugin |
|--------|--------|
| Shooting guns ("shoot guns") | SneakyGuns |
| Throwing dynamite ("throw dynamite") | SneakyCrime, SneakyGuns (slingshot ammo) |
