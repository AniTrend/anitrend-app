package com.mxt.anitrend.ui.profile

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.view.SingleChoiceFilterChips

private val profileSectionLabelResources = listOf(
    R.string.profile_section_overview,
    R.string.profile_section_media,
    R.string.profile_section_text,
)

@Composable
internal fun ProfileSectionChips(
    selectedSectionIndex: Int,
    onSectionSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedLabel = profileSectionLabelResources.getOrElse(selectedSectionIndex) {
        profileSectionLabelResources.first()
    }
    SingleChoiceFilterChips(
        options = profileSectionLabelResources,
        selected = selectedLabel,
        label = { stringResource(it) },
        onSelected = { selected -> onSectionSelected(profileSectionLabelResources.indexOf(selected)) },
        modifier = modifier,
    )
}

@Preview(name = "Profile section chips", showBackground = true, widthDp = 360, heightDp = 56)
@Composable
private fun ProfileSectionChipsPreview() {
    AniTrendTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            ProfileSectionChips(
                selectedSectionIndex = 0,
                onSectionSelected = {},
            )
        }
    }
}
