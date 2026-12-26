package com.orderafk.sadetv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.orderafk.sadetv.R

internal const val MUTED_BADGE_TAG = "muted_badge"

/**
 * Tells that the silence is intended while no controls are on screen. For both
 * UIs, hence without their themes. Lets touches through to the video.
 */
@Composable
internal fun MutedBadge(style: TextStyle, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .testTag(MUTED_BADGE_TAG)
            .clip(CardShape)
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(R.drawable.ic_volume_off),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            colorFilter = ColorFilter.tint(Color.White),
        )
        BasicText(stringResource(R.string.sound_off), style = style.copy(color = Color.White))
    }
}
