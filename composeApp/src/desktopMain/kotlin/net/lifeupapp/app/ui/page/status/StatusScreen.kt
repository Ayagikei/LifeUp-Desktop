package net.lifeupapp.app.ui.page.status

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.stringResource

@Composable
fun StatusScreen(modifier: Modifier = Modifier) {
    val global = AppStore.current
    val scope = rememberCoroutineScope()
    val store = remember { StatusStore(scope, global) }
    OnCloudChange(CloudChange.Wallet, CloudChange.Skills,
        busy = store.actions.busy || store.state == PageState.Loading) { store.reload() }
    PageScaffold(
        modifier = modifier,
        title = { Text(stringResource(Res.string.module_status)) },
        actions = {
            DeskIconButton(store::reload) { Icon(Icons.Default.Refresh, stringResource(Res.string.growthx_refresh)) }
        },
        pageState = store.state,
    ) {
        store.data?.let { StatusContent(it, store.actions, store::reloadAfterChange) }
    }
}
