package net.lifeupapp.app.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lifeupdesktop.composeapp.generated.resources.Res
import lifeupdesktop.composeapp.generated.resources.ic_coin
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.coin
import org.jetbrains.compose.resources.painterResource

@Composable
fun CoinAmount(
    value: String,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
    iconSize: androidx.compose.ui.unit.Dp = AppDimens.iconSm,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (showIcon) {
            Image(
                painter = painterResource(Res.drawable.ic_coin),
                contentDescription = null,
                modifier = Modifier.size(iconSize)
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = value,
            color = MaterialTheme.colors.coin,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp
        )
    }
}
