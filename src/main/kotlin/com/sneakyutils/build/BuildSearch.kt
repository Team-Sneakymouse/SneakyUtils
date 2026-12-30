package com.sneakyutils.build

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.format.NamedTextColor
import java.time.Duration

/** The window that asks what to search for. */
internal object BuildSearch {
    private const val INPUT = "block"

    /** [answer] gets what was typed, or null for "Back"; on whatever thread Paper calls it. */
    fun dialog(before: String, answer: (String?) -> Unit): Dialog {
        val options = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build()
        val input = DialogInput.text(INPUT, Component.text("Block")).width(220).maxLength(40).initial(before).build()
        val search = ActionButton.builder(Component.text("Search", NamedTextColor.GREEN)).width(110)
            .action(DialogAction.customClick({ response, _ -> answer(response.getText(INPUT).orEmpty()) }, options)).build()
        val back = ActionButton.builder(Component.text("Back", NamedTextColor.GRAY)).width(110)
            .action(DialogAction.customClick({ _, _ -> answer(null) }, options)).build()
        return Dialog.create { builder ->
            builder.empty()
                .base(DialogBase.builder(Component.text("Search for a block")).canCloseWithEscape(true).inputs(listOf(input)).build())
                .type(DialogType.confirmation(search, back))
        }
    }
}
