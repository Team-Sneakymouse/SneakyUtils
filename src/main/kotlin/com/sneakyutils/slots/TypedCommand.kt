package com.sneakyutils.slots

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer

/** The box to type a slot's command in, for a [SlotWindow]. */
internal object TypedCommand {
    private val ONCE = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build()

    fun ask(plugin: JavaPlugin, p: Player, was: String, answer: Consumer<String?>) {
        val answered = AtomicBoolean()
        fun button(name: String, read: (io.papermc.paper.dialog.DialogResponseView) -> String?) = ActionButton.builder(Component.text(name)).width(120)
            .action(DialogAction.customClick({ view, who ->
                if (who !== p && (who as? Player)?.uniqueId != p.uniqueId || !answered.compareAndSet(false, true)) return@customClick
                val typed = read(view)
                if (plugin.isEnabled) plugin.server.scheduler.runTask(plugin, Runnable { answer.accept(typed) })
            }, ONCE)).build()
        val base = DialogBase.builder(Component.text("What does the button say?"))
            .body(listOf(DialogBody.plainMessage(Component.text("It runs as you, with what you are allowed to do. ${SlotButtons.TARGET} is whoever you look at.", NamedTextColor.GRAY))))
            .inputs(listOf(DialogInput.text("line", Component.text("Command")).initial(if (was.isEmpty()) "/" else "/$was").maxLength(Binding.LONGEST + 1).width(300).build()))
            .build()
        p.showDialog(Dialog.create { it.empty().base(base).type(DialogType.confirmation(button("Set it") { v -> v.getText("line") }, button("Back") { null })) })
    }
}
