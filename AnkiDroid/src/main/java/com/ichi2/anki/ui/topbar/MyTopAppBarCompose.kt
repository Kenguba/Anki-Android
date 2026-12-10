// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.topbar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.R
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens.NavMode
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

/**
 * Shared custom top app bar for all Compose settings screens.
 * Consumes the exact same [MyTopAppBarTokens] as [MyTopAppBarView].
 */
@Composable
fun MyTopAppBar(
    title: String,
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier,
    navMode: NavMode = NavMode.BACK,
    subtitle: String? = null,
    height: Dp = MyTopAppBarTokens.CONTENT_HEIGHT_DP.dp,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val bg = Color(MyTopAppBarTokens.pageBg(context))
    val ink = Color(MyTopAppBarTokens.inkPrimary(context))
    val subInk = Color(MyTopAppBarTokens.inkSecondary(context))

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(bg)
                .statusBarsPadding()
                .height(height)
                .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (navMode) {
            NavMode.CLOSE -> {
                IconButton(onClick = onNavigate, modifier = Modifier.size(ShareStyleTokens.TP_48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.close_icon),
                        contentDescription = stringResource(CommonR.string.close),
                        modifier = Modifier.size(ShareStyleTokens.IC_24.dp),
                        tint = ink,
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            NavMode.BACK -> {
                IconButton(onClick = onNavigate, modifier = Modifier.size(ShareStyleTokens.TP_48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_arrow_back_24),
                        contentDescription = stringResource(AppCompatR.string.abc_action_bar_up_description),
                        modifier = Modifier.size(ShareStyleTokens.IC_24.dp),
                        tint = ink,
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            NavMode.NONE -> {
                Spacer(Modifier.width(12.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = ink,
                fontSize = MyTopAppBarTokens.TITLE_TEXT_SIZE_SP.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = subInk,
                    fontSize = MyTopAppBarTokens.SUBTITLE_TEXT_SIZE_SP.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}
