# Paystubs: one a day

Rob's rule (2026-12-27): a player gets one paystub per job per day, holding everything earned since the last one. It
covers every paystub, casino slips included. `com.sneakyutils.paystubs.Paystubs` is the one place that decides.

```kotlin
// wherever a payment hands out the item
if (carriesNone(player)) Paystubs.handOut(player, "surfing") { give(player) }   // give answers whether it handed one over

// once, on enable: a stub that was refused is offered on the next day
Paystubs.due(this, "surfing") { p -> if (holdsPay(p)) ensure(p) }
```

- **The money never waits on this.** Pay into your own account first, whatever `handOut` answers.
- **The limit is the account's** (player UUID): another character gets no second stub. The money stays the character's.
- **The day** starts at midnight in the server's time zone. Use `today()`, `dayStart()` and `untilTomorrow()` for daily
  cash limits too, so a new stub and a new limit come together.
- **`due` handlers** run at midnight, and 4 seconds after a join or character load, only for a character that was
  refused before.
- Kept in `plugins/SneakyUtils/paystubs.txt`, so a restart gives nobody a second one.
- In tests set `Paystubs.clock` to move the day, and set it back afterwards.
