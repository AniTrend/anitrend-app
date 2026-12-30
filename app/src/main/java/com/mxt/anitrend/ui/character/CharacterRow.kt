package com.mxt.anitrend.ui.character

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag

import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.util.KeyUtil

private const val CHARACTER_CARD_TAG = "character-row-card"
private const val CHARACTER_IMAGE_TAG = "character-row-image"
private const val FAVORITE_INDICATOR_TAG = "character-row-favorite-indicator"

@Composable
internal fun CharacterRow(
    characterName: String,
    imageUrl: String?,
    isFavourite: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cardColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val typography = MaterialTheme.typography
    val nameStyle =
        remember(typography) {
            typography.bodyMedium.copy(
                letterSpacing = 0.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            )
        }

    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().testTag(CHARACTER_CARD_TAG),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f / KeyUtil.AspectRatio)
                        .testTag(CHARACTER_IMAGE_TAG),
                ) {
                    AniTrendImage(
                        model = imageUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                Text(
                    text = characterName,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    style = nameStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isFavourite) {
                Icon(
                    painter = painterResource(R.drawable.ic_star_grey_600_24dp),
                    contentDescription = stringResource(R.string.text_item_in_favourites),
                    modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(dimensionResource(R.dimen.xl_margin))
                        .size(dimensionResource(R.dimen.menu_item_icon_size))
                        .testTag(FAVORITE_INDICATOR_TAG),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@ExperiencePreviews
@Composable
private fun CharacterRowPreview() = CharacterRowContent(theme = "light")

@Preview(name = "Character row dark", showBackground = true, widthDp = 360)
@Composable
private fun CharacterRowDarkPreview() = CharacterRowContent(theme = "dark")

@Preview(name = "Character row AMOLED", showBackground = true, widthDp = 360)
@Composable
private fun CharacterRowAmoledPreview() = CharacterRowContent(theme = "black")

@Composable
private fun CharacterRowContent(theme: String) {
    val context = LocalContext.current
    val imageUrl = "android.resource://${context.packageName}/${R.drawable.reg_bg}"

    AniTrendTheme(theme = theme) {
        Box(modifier = Modifier.fillMaxWidth().padding(dimensionResource(R.dimen.lg_margin))) {
            CharacterRow(
                characterName = "Spike Spiegel",
                imageUrl = imageUrl,
                isFavourite = true,
                onClick = {},
            )
        }
    }
}
