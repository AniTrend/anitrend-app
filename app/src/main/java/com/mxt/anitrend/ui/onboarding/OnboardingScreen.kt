package com.mxt.anitrend.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews
import com.mxt.anitrend.view.activity.base.OnboardingViewModel.OnboardingPage
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingScreen(
    currentPage: OnboardingPage,
    authenticated: Boolean,
    connecting: Boolean,
    onPageChanged: (OnboardingPage) -> Unit,
    onConnect: () -> Unit,
    onGuest: () -> Unit,
    onContinue: () -> Unit,
    onPrivacy: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val pages = OnboardingPage.entries
    val pager = rememberPagerState(initialPage = currentPage.ordinal, pageCount = { pages.size })
    val onPageChangedLatest by rememberUpdatedState(onPageChanged)
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { onPageChangedLatest(pages[it]) }
    }
    Surface(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalPager(
                state = pager,
                key = { pages[it].name },
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("onboarding-pager"),
            ) { index ->
                OnboardingPageContent(pages[index])
            }
            BoxWithConstraints(Modifier.widthIn(max = AniTrendLayout.proseMaxWidth).fillMaxWidth().padding(AniTrendLayout.screenInset)) {
                val wide = maxWidth >= 600.dp
                Column(verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = stringResource(R.string.label_onboarding_page, pager.currentPage + 1, pages.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            repeat(pages.size) { index ->
                                Box(
                                    Modifier.width(if (index == pager.currentPage) 24.dp else 8.dp).height(8.dp)
                                        .background(if (index == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                )
                            }
                        }
                    }
                    if (pager.currentPage == pages.lastIndex) {
                        if (authenticated) {
                            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth(), enabled = !connecting) {
                                Text(stringResource(R.string.action_onboarding_continue))
                            }
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                maxItemsInEachRow = if (wide) 2 else 1,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(onClick = onConnect, modifier = Modifier.weight(1f), enabled = !connecting) {
                                    if (connecting) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(AniTrendLayout.compactSpacing))
                                    }
                                    Text(stringResource(R.string.action_onboarding_connect))
                                }
                                Button(onClick = onGuest, modifier = Modifier.weight(1f), enabled = !connecting) {
                                    Text(stringResource(R.string.action_onboarding_guest))
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(
                                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                                enabled = !connecting && !pager.isScrollInProgress,
                            ) { Text(stringResource(R.string.action_onboarding_previous)) }
                            onPrivacy?.let { action ->
                                TextButton(onClick = action, enabled = !connecting) { Text(stringResource(R.string.action_onboarding_privacy)) }
                            }
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing)) {
                            if (pager.currentPage > 0) {
                                TextButton(
                                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                                    enabled = !pager.isScrollInProgress,
                                ) { Text(stringResource(R.string.action_onboarding_previous)) }
                            }
                            Button(
                                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                                enabled = !pager.isScrollInProgress,
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.action_onboarding_next)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingPageContent(page: OnboardingPage) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AniTrendLayout.screenInset).testTag("onboarding-page:${page.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.sectionSpacing),
    ) {
        Column(modifier = Modifier.widthIn(max = AniTrendLayout.proseMaxWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing)) {
            Text(stringResource(page.titleRes), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(stringResource(page.descriptionRes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OnboardingIllustration(page, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun OnboardingIllustration(page: OnboardingPage, modifier: Modifier) {
    val description = stringResource(page.illustrationDescriptionRes)
    val colors = MaterialTheme.colorScheme
    val compact = LocalDensity.current.fontScale >= 1.5f || LocalConfiguration.current.screenHeightDp < 600
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val outline = remember { Stroke(width = 1.5f) }
    Surface(
        modifier = Modifier.widthIn(max = 280.dp).then(modifier).fillMaxWidth().heightIn(max = 180.dp)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Image
            },
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
    ) {
        Column {
            Canvas(Modifier.width(if (compact) 176.dp else 280.dp).aspectRatio(280f / 136f).align(Alignment.CenterHorizontally)) {
                val width = size.width
                val sx = width / 280f
                val sy = size.height / 136f
                withTransform({
                    translate(if (rtl) width else 0f, 0f)
                    scale(if (rtl) -sx else sx, sy, pivot = Offset.Zero)
                }) {
                    when (page) {
                        OnboardingPage.DISCOVER -> {
                            drawRoundRect(colors.onSurfaceVariant, Offset(20f, 4f), Size(240f, 26f), CornerRadius(16f), style = outline)
                            drawCircle(colors.onSurfaceVariant, 5f, Offset(36f, 16f), style = outline)
                            drawLine(colors.onSurfaceVariant, Offset(40f, 20f), Offset(45f, 25f), 1.5f)
                            drawRoundRect(colors.primaryContainer, Offset(34f, 38f), Size(72f, 14f), CornerRadius(16f))
                            drawRoundRect(colors.secondaryContainer, Offset(174f, 38f), Size(72f, 14f), CornerRadius(16f))
                            drawRoundRect(colors.primaryContainer, Offset(44f, 56f), Size(52f, 78f), CornerRadius(16f))
                            drawRoundRect(colors.tertiaryContainer, Offset(184f, 56f), Size(52f, 78f), CornerRadius(16f))
                        }
                        OnboardingPage.TRACK -> {
                            drawRoundRect(colors.surfaceContainerHighest, Offset(20f, 8f), Size(240f, 64f), CornerRadius(16f))
                            drawRoundRect(colors.primaryContainer, Offset(32f, 20f), Size(32f, 40f), CornerRadius(8f))
                            drawLine(colors.onSurfaceVariant, Offset(80f, 24f), Offset(228f, 24f), 3f)
                            drawLine(colors.outline, Offset(80f, 40f), Offset(184f, 40f), 3f)
                            drawLine(colors.primary, Offset(80f, 56f), Offset(204f, 56f), 3f)
                            drawRoundRect(colors.secondaryContainer, Offset(168f, 92f), Size(92f, 28f), CornerRadius(16f))
                            drawRoundRect(colors.primaryContainer, Offset(20f, 92f), Size(32f, 28f), CornerRadius(16f))
                            drawRoundRect(colors.primaryContainer, Offset(120f, 92f), Size(32f, 28f), CornerRadius(16f))
                            drawLine(colors.onPrimaryContainer, Offset(28f, 106f), Offset(44f, 106f), 2f)
                            drawLine(colors.onPrimaryContainer, Offset(128f, 106f), Offset(144f, 106f), 2f)
                            drawLine(colors.onPrimaryContainer, Offset(136f, 98f), Offset(136f, 114f), 2f)
                            drawLine(colors.primary, Offset(64f, 106f), Offset(108f, 106f), 3f)
                        }
                        OnboardingPage.SOCIAL -> {
                            drawRoundRect(colors.surfaceContainerHighest, Offset(20f, 8f), Size(240f, 76f), CornerRadius(16f))
                            drawCircle(colors.primaryContainer, 12f, Offset(44f, 30f))
                            drawLine(colors.onSurfaceVariant, Offset(68f, 24f), Offset(208f, 24f), 3f)
                            drawLine(colors.outline, Offset(68f, 42f), Offset(236f, 42f), 3f)
                            drawLine(colors.outline, Offset(68f, 60f), Offset(180f, 60f), 3f)
                            drawLine(colors.outline, Offset(44f, 84f), Offset(44f, 112f), 1.5f)
                            drawLine(colors.outline, Offset(44f, 112f), Offset(60f, 112f), 1.5f)
                            drawRoundRect(colors.secondaryContainer, Offset(60f, 96f), Size(200f, 32f), CornerRadius(16f))
                        }
                        OnboardingPage.START -> {
                            drawCircle(colors.primary, 16f, Offset(140f, 24f))
                            drawLine(colors.outline, Offset(140f, 40f), Offset(140f, 56f), 1.5f)
                            drawLine(colors.outline, Offset(70f, 56f), Offset(210f, 56f), 1.5f)
                            drawLine(colors.outline, Offset(70f, 56f), Offset(70f, 88f), 1.5f)
                            drawLine(colors.outline, Offset(210f, 56f), Offset(210f, 88f), 1.5f)
                            drawRoundRect(colors.primaryContainer, Offset(20f, 88f), Size(100f, 40f), CornerRadius(16f))
                            drawRoundRect(colors.secondaryContainer, Offset(160f, 88f), Size(100f, 40f), CornerRadius(16f))
                            drawCircle(colors.onPrimaryContainer, 8f, Offset(64f, 108f), style = outline)
                            drawCircle(colors.onPrimaryContainer, 8f, Offset(76f, 108f), style = outline)
                            drawCircle(colors.onSecondaryContainer, 7f, Offset(210f, 102f), style = outline)
                            drawArc(colors.onSecondaryContainer, 180f, 180f, false, Offset(198f, 110f), Size(24f, 14f), style = outline)
                        }
                    }
                }
            }
            when (page) {
                OnboardingPage.DISCOVER -> IllustrationLabels(stringResource(R.string.anime), stringResource(R.string.manga))
                OnboardingPage.TRACK -> Text(stringResource(R.string.drawer_title_airing), modifier = Modifier.align(Alignment.End).padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
                OnboardingPage.SOCIAL -> Unit
                OnboardingPage.START -> IllustrationLabels(stringResource(R.string.label_onboarding_anilist), stringResource(R.string.label_onboarding_guest))
            }
        }
    }
}

@Composable
private fun IllustrationLabels(first: String, second: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(first, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        Text(second, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

@ExperiencePreviews
@Composable
private fun OnboardingDiscoverPreview() = OnboardingSample("light", OnboardingPage.DISCOVER)

@Preview(name = "Onboarding dark", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun OnboardingDarkPreview() = OnboardingSample("dark", OnboardingPage.START)

@Preview(name = "Onboarding AMOLED", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun OnboardingBlackPreview() = OnboardingSample("black", OnboardingPage.TRACK)

@Preview(name = "Onboarding large text", showBackground = true, widthDp = 320, heightDp = 800, fontScale = 2f)
@Composable
private fun OnboardingStartLargeFontPreview() = OnboardingSample("light", OnboardingPage.START)

@Composable
private fun OnboardingSample(theme: String, page: OnboardingPage) {
    AniTrendTheme(theme = theme) {
        OnboardingScreen(page, false, false, {}, {}, {}, {}, {}, modifier = Modifier.height(800.dp))
    }
}
