package com.orderafk.sadetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.orderafk.sadetv.ui.theme.SadeTvDimens
import java.util.Locale

/** Corner shape of every card, button and panel row. */
internal val CardShape: Shape = RoundedCornerShape(SadeTvDimens.CardCorner)

/**
 * Channel logo on a light tile, because most logos are drawn for a light
 * background. Shows the channel's initials until, or instead of, the logo.
 *
 * @param onHighlight the row behind already has the usual color of the initials' tile.
 */
@Composable
internal fun ChannelLogo(
    name: String,
    logo: String?,
    monogramStyle: TextStyle,
    modifier: Modifier = Modifier,
    onHighlight: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    var loaded by remember(logo) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(CardShape)
            .background(
                when {
                    loaded -> Color.White
                    onHighlight -> colors.secondaryContainer
                    else -> colors.primaryContainer
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Text(
                text = remember(name) { monogram(name) },
                // Decorative: the full name is always next to it.
                modifier = Modifier.clearAndSetSemantics { },
                style = monogramStyle,
                fontWeight = FontWeight.Bold,
                color = if (onHighlight) colors.onSecondaryContainer else colors.onPrimaryContainer,
                maxLines = 1,
            )
        }
        if (logo != null) {
            AsyncImage(
                model = logo,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(8.dp),
                onSuccess = { loaded = true },
                onError = { loaded = false },
                contentScale = ContentScale.Fit,
            )
        }
    }
}

private val TURKISH: Locale = Locale.forLanguageTag("tr")

/** "TV8" stays "TV8", "Star TV" becomes "STAR", "Kanal D" "KD" and "Habertürk" "HA". */
internal fun monogram(name: String): String {
    val all = name.split(' ', '-', '_').filter { it.isNotEmpty() }
    // Without this, "Show TV" and "Star TV" would both be "ST".
    val words = all.filterNot { it.equals("TV", ignoreCase = true) }.ifEmpty { all }
    val text = when {
        words.isEmpty() -> "TV"
        words.sumOf { it.length } <= 4 -> words.joinToString("")
        words.size == 1 -> words[0].take(2)
        // Keep channel numbers recognizable: "Kanal 7" is "K7", "TRT Spor 2" is "TS2".
        else -> words.take(3).joinToString("") { if (it[0].isDigit()) it.take(3) else it.take(1) }
    }
    return text.uppercase(TURKISH)
}
