# Punches

A player's first 5 bare-handed punches at another player do nothing: no damage and no knockback. Whoever keeps
swinging hurts them from the 6th on. 60 seconds without a punch at that player and the 5 free ones are back.

- Counted for each pair on its own: Ann's punches at Bob say nothing about Ann and Cat, or about Bob hitting back.
- The minute runs from the last punch, so the free ones don't come back in the middle of a fight.
- Only an empty main hand punches. Weapons, held items and powers hurt at once, and so do punches at mobs and NPCs.
- A free punch is a cancelled `EntityDamageByEntityEvent` (at `LOWEST`), so listeners with `ignoreCancelled = true`
  don't see it. `PrePlayerAttackEntityEvent` still fires: sneak-punching someone for a feature works as before.

Numbers: `PunchRules.FREE` and `PunchRules.REST_MILLIS` in `com.sneakyutils.punches`. Kept in memory only.
