# Score boards

While something with scores is on (a fashion show, a contest), the admins can watch it on the Dashboard's Shows page.
The plugin that runs it describes the board through `Boards` (`com.sneakyutils.boards`); SneakyDashboardLink reads all
of them and sends them to the Dashboard. Neither side depends on the other, only on SneakyUtils. It works like
[tracked things](tracking.md).

```java
Boards boards = SneakyUtils.getBoards();
boards.register(plugin, () -> show == null ? List.of() : List.of(
    Board.builder("runway", show.id, "Project Runway").state("walks").columns("Moves", "Claps")
        .row(BoardRow.builder(characterId, "Pryscylla").state("walking").score(146).cells("140", "6").build())
        .build()));

// when a score moves:
boards.changed();
```

`register(owner, source)` adds a source that returns the boards that are on now, best row first. It is called on the
server thread about once a second and soon after `changed()`, so read only what the plugin keeps in memory. A source
that throws is left out (logged once until it works again). The registration ends with `close()` or when the owner
disables. The builders check the format and throw `IllegalArgumentException`; text and rows past what the Dashboard
takes are cut by SneakyDashboardLink, not refused.

## Buttons

A board may have fixed actions (`action(id, label)`), and each row says which of them would work on it now
(`actions(ids)`). The board's `actions` and `log` and a row's `note` and `actions` go only to the people who may use
the buttons; every admin sees the rest, so don't put a hint about them into a title, score or cell.

Boards go one way. A click comes back through the owning plugin's own database function plus `NOTIFY`, like the
Dashboard's other edits, and the plugin enforces every limit itself. SneakyRunway is the example (its
`docs/DESIGN.md`, "Nudges"). There is never an action that takes a command or free text.
