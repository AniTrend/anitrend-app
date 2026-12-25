package com.mxt.anitrend.ui.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews

internal enum class AboutAction(@StringRes val titleRes: Int, @DrawableRes val iconRes: Int, val uri: String?) {
    RATE(R.string.text_about_rate_play_store, R.drawable.ic_cloud_download_white_24dp, "market://details?id=com.mxt.anitrend"),
    SOCIAL(R.string.text_about_follow_twitter, R.drawable.ic_share_white_24dp, "https://twitter.com/anitrend_app"),
    GITHUB(R.string.text_about_github, R.drawable.ic_code_grey_600_24dp, "https://github.com/AniTrend"),
    WEBSITE(R.string.text_about_website, R.drawable.ic_link_white_24dp, "https://anitrend.co"),
    CHANGELOG(R.string.text_what_is_new, R.drawable.ic_fiber_new_white_24dp, null),
    FAQ(R.string.text_about_frequently_asked_questions, R.drawable.ic_help_grey_600_24dp, "https://anitrend.gitbook.io/project/faq"),
    SUPPORT(R.string.action_support, R.drawable.ic_patreon_logo, null),
    LOGGING(R.string.title_activity_logging, R.drawable.ic_code_grey_600_24dp, null),
    CHECK_UPDATES(R.string.drawer_title_update, R.drawable.ic_cloud_download_white_24dp, null),
    TERMS(R.string.text_about_terms_and_conditions, R.drawable.ic_privacy_grey_600_24dp, "https://github.com/AniTrend/anitrend-app/blob/develop/TERMS_OF_SERVICE.md"),
    CONDUCT(R.string.text_about_code_of_conduct, R.drawable.ic_privacy_grey_600_24dp, "https://github.com/AniTrend/anitrend-app/blob/develop/CODE_OF_CONDUCT.md"),
}

@Composable
internal fun AboutScreen(
    versionName: String,
    onAction: (AboutAction) -> Unit,
    isUpdateChannelVisible: Boolean = false,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = AniTrendLayout.contentMaxWidth).fillMaxSize(),
                contentPadding = PaddingValues(AniTrendLayout.screenInset),
                verticalArrangement = Arrangement.spacedBy(AniTrendLayout.sectionSpacing),
            ) {
                item(key = "about:identity") {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing)) {
                        Image(painterResource(R.mipmap.ic_launcher_foreground), null, modifier = Modifier.size(64.dp))
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                        Text(stringResource(R.string.text_about_application_version, versionName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item(key = "about:general") {
                    AboutGroup(stringResource(R.string.text_about_general_information)) {
                        Text(stringResource(R.string.app_description), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(max = AniTrendLayout.proseMaxWidth).padding(bottom = AniTrendLayout.relatedSpacing))
                        AboutActionRow(AboutAction.RATE, onAction)
                        AboutActionRow(AboutAction.SOCIAL, onAction)
                    }
                }
                item(key = "about:additional") {
                    AboutGroup(stringResource(R.string.text_about_additional_information)) {
                        AboutActionRow(AboutAction.GITHUB, onAction)
                        AboutActionRow(AboutAction.WEBSITE, onAction)
                        AboutActionRow(AboutAction.CHANGELOG, onAction)
                        AboutActionRow(AboutAction.FAQ, onAction)
                        AboutActionRow(AboutAction.SUPPORT, onAction)
                        AboutActionRow(AboutAction.LOGGING, onAction)
                        if (isUpdateChannelVisible) AboutActionRow(AboutAction.CHECK_UPDATES, onAction)
                    }
                }
                item(key = "about:legal") {
                    AboutGroup(stringResource(R.string.text_about_legal_information)) {
                        AboutActionRow(AboutAction.TERMS, onAction)
                        AboutActionRow(AboutAction.CONDUCT, onAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(AniTrendLayout.screenInset)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = AniTrendLayout.relatedSpacing).semantics { heading() })
            content()
        }
    }
}

@Composable
private fun AboutActionRow(action: AboutAction, onAction: (AboutAction) -> Unit) {
    val label = stringResource(action.titleRes)
    val description = when (action) {
        AboutAction.CHANGELOG -> stringResource(R.string.about_whats_new_content_description)
        AboutAction.LOGGING,
        AboutAction.CHECK_UPDATES,
        -> label
        else -> stringResource(R.string.about_external_link_content_description, label)
    }
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        leadingContent = { Icon(painterResource(action.iconRes), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingContent = {
            val trailingIconRes = when (action) {
                AboutAction.CHANGELOG,
                AboutAction.LOGGING,
                AboutAction.CHECK_UPDATES,
                -> R.drawable.ic_chevron_right_grey_600_24dp
                else -> R.drawable.ic_link_white_24dp
            }
            Icon(
                painterResource(trailingIconRes),
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { onAction(action) }.semantics(mergeDescendants = true) { contentDescription = description },
    )
}

@ExperiencePreviews
@Composable
private fun AboutScreenPreview() {
    AniTrendTheme { AboutScreen(versionName = "Preview", onAction = {}) }
}
