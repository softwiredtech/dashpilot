package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datamodel.dash.DashboardConfig
import com.softwiredtech.dashpilot.datamodel.dash.availableDashboards
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import com.softwiredtech.dashpilot.ui.theme.OnAccentColor

@Composable
fun DashboardGallery(
    selectedDashboardId: String,
    onSelect: (DashboardConfig) -> Unit,
    onPreview: (DashboardConfig) -> Unit
) {
    val count = availableDashboards.size
    val middle = Int.MAX_VALUE / 2
    val pager = rememberPagerState(
        initialPage = middle - middle % count + availableDashboards.indexOfFirst { it.id == selectedDashboardId }.coerceAtLeast(0),
        pageCount = { Int.MAX_VALUE }
    )
    val scope = rememberCoroutineScope()
    val focused = availableDashboards[pager.settledPage % count]
    val selected = focused.id == selectedDashboardId
    val previewsLabel = stringResource(R.string.dashboard_gallery_previews)
    val focusedState = stringResource(
        R.string.dashboard_gallery_state, stringResource(focused.nameRes), pager.settledPage % count + 1, count
    )
    val nextLabel = stringResource(R.string.dashboard_next)
    val previousLabel = stringResource(R.string.dashboard_previous)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                // One element for TalkBack: the focused dashboard and its
                // position, with actions to browse.
                .clearAndSetSemantics {
                    contentDescription = previewsLabel
                    stateDescription = focusedState
                    this.selected = selected
                    customActions = listOf(
                        CustomAccessibilityAction(nextLabel) {
                            scope.launch { pager.animateScrollToPage(pager.settledPage + 1) }
                            true
                        },
                        CustomAccessibilityAction(previousLabel) {
                            scope.launch { pager.animateScrollToPage(pager.settledPage - 1) }
                            true
                        }
                    )
                }
        ) {
            val cardWidth = (maxWidth * 0.72f).coerceAtMost(480.dp)
            HorizontalPager(
                state = pager,
                pageSize = PageSize.Fixed(cardWidth),
                beyondViewportPageCount = 1,
                contentPadding = PaddingValues(horizontal = (maxWidth - cardWidth) / 2),
                modifier = Modifier.fillMaxWidth().height(cardWidth * 9f / 16f + 32.dp)
            ) { page ->
                val dashboard = availableDashboards[page % count]
                val offset = (page - pager.currentPage) - pager.currentPageOffsetFraction
                val distance = abs(offset).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                        .zIndex(1f - abs(offset))
                        .graphicsLayer {
                            translationX = -offset * size.width * 0.57f
                            translationY = distance * 12.dp.toPx()
                            scaleX = 1f - distance * 0.18f
                            scaleY = 1f - distance * 0.18f
                            alpha = if (abs(offset) > 1.01f) 0f else 1f - distance * 0.35f
                        }
                        .shadow(12.dp, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp)).background(DarkColors.Surface)
                        .border(2.dp, Color.White.copy(alpha = 1f - distance * 0.65f), RoundedCornerShape(12.dp))
                        // Tapping a card only browses; the preview opens solely via the explicit
                        // Preview button so swiping through the gallery never launches it by accident.
                        .clickable(enabled = page != pager.settledPage && abs(offset) <= 1.01f) {
                            scope.launch { pager.animateScrollToPage(page) }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (dashboard.screenshotRes != 0) {
                        Image(
                            painterResource(dashboard.screenshotRes),
                            contentDescription = stringResource(dashboard.nameRes),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(stringResource(dashboard.nameRes), color = Color.White)
                    }
                }
            }
        }
        // The carousel already reads the name and position.
        Row(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(focused.nameRes), color = Color.White, fontSize = 16.sp,
                modifier = Modifier.weight(1f))
            Text(stringResource(R.string.dashboard_gallery_position, pager.settledPage % count + 1, count),
                color = DarkColors.TextMuted, fontSize = 13.sp)
        }
        val previewButton = @Composable { modifier: Modifier ->
            OutlinedButton(onClick = { onPreview(focused) }, modifier = modifier) {
                Text(stringResource(R.string.dashboard_gallery_preview), color = Color.White)
            }
        }
        val useButton = @Composable { modifier: Modifier ->
            Button(
                onClick = { onSelect(focused) },
                enabled = !selected,
                modifier = modifier,
                colors = ButtonDefaults.buttonColors(containerColor = AccentColor, contentColor = OnAccentColor)
            ) {
                Text(stringResource(if (selected) R.string.dashboard_gallery_selected else R.string.dashboard_gallery_use))
            }
        }
        // Stacked with large text, so the labels fit.
        if (LocalDensity.current.fontScale >= 1.5f) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                previewButton(Modifier.fillMaxWidth())
                useButton(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                previewButton(Modifier.weight(1f))
                useButton(Modifier.weight(1f))
            }
        }
        Text(stringResource(R.string.dashboard_gallery_hint), color = DarkColors.TextMuted, fontSize = 13.sp)
    }
}
