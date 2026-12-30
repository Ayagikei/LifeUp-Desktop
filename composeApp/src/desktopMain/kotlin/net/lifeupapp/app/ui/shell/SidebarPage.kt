package net.lifeupapp.app.ui.shell

import androidx.compose.ui.input.key.Key
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.page.Screen
import org.jetbrains.compose.resources.StringResource

// Keep shortcuts stable even when the sidebar order changes.
internal enum class SidebarPage(
    val screen: Screen,
    val label: StringResource,
    val icon: Mark,
    val key: Key,
    val shortcut: String,
) {
    Tasks(Screen.Tasks, Res.string.module_tasks, Mark.Tasks, Key.One, "1"),
    History(Screen.History, Res.string.module_history, Mark.History, Key.Two, "2"),
    Templates(Screen.Templates, Res.string.module_templates, Mark.Templates, Key.Nine, "9"),
    Pomodoro(Screen.Pomodoro, Res.string.module_pomodoro, Mark.Focus, Key.Eight, "8"),
    Feelings(Screen.Feelings, Res.string.module_feelings, Mark.Journal, Key.Seven, "7"),
    Status(Screen.Status, Res.string.module_status, Mark.Stats, Key.Three, "3"),
    Achievements(Screen.Achievements, Res.string.module_achievements, Mark.Trophy, Key.Five, "5"),
    Shop(Screen.Shop, Res.string.module_shop, Mark.Store, Key.Four, "4"),
    Inventory(Screen.Inventory, Res.string.shopx_inventory, Mark.Backpack, Key.B, "B"),
    Synthesis(Screen.Synthesis, Res.string.module_synthesis, Mark.Craft, Key.Six, "6"),
    Reports(Screen.Save, Res.string.desk_data, Mark.Reports, Key.Zero, "0"),
    Settings(Screen.Config, Res.string.module_settings, Mark.Settings, Key.Comma, ",");

    val availableOffline get() = this == Settings || this == Pomodoro
    val loadsWallet get() = this == Shop || this == Inventory || this == Status

    companion object {
        val groups = listOf(
            Res.string.desk_daily to listOf(Tasks, History, Templates, Pomodoro, Feelings),
            Res.string.desk_growth to listOf(Status, Achievements, Shop, Inventory, Synthesis),
            Res.string.desk_tools to listOf(Reports, Settings)
        )
    }
}
