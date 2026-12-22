package com.orderafk.sadetv.ui.touch

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.orderafk.sadetv.ui.CardShape
import com.orderafk.sadetv.ui.theme.SadeTvDimens

private val ButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)

/** Main action: filled, at least 56dp high. */
@Composable
internal fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = SadeTvDimens.MinTouchTarget),
        enabled = enabled,
        shape = CardShape,
        contentPadding = ButtonPadding,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Alternative action: outlined with a clearly visible border. */
@Composable
internal fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = SadeTvDimens.MinTouchTarget),
        shape = CardShape,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        contentPadding = ButtonPadding,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun LargeIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    val colors = if (highlighted) IconButtonDefaults.filledIconButtonColors() else IconButtonDefaults.iconButtonColors()
    IconButton(onClick = onClick, modifier = Modifier.size(SadeTvDimens.MinTouchTarget), colors = colors) {
        Icon(painterResource(icon), contentDescription = description, modifier = Modifier.size(32.dp))
    }
}
