package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.Icons
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datamodel.dash.DashboardType
import com.softwiredtech.dashpilot.datamodel.dash.availableDashboards
import com.softwiredtech.dashpilot.datamodel.dash.dashboardById
import com.softwiredtech.dashpilot.datamodel.dash.riveDashboardRequiresGpuCanvas
import com.softwiredtech.dashpilot.datamodel.dash.saveSelectedDashboard
import com.softwiredtech.dashpilot.datasource.DataSourceType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlin.math.abs

private val swipeableDashboards = availableDashboards.filter { it.type == DashboardType.WEB || it.type == DashboardType.RIVE }

private const val WEB_TYPE = "web"
private const val DEV_RIVE_TYPE = "dev_rive"
private const val DONE_VISIBLE_MS = 4000L

// Latest drive state, read only when a swipe ends so telemetry doesn't
// recompose the dashboard.
private class DriveSnapshot(var speed: Float = 0f, var demo: Boolean = false)

@Composable
fun DashboardScreen(
    dashboardType: String,
    dashboardUrl: String,
    dashStateFlow: Flow<DashState>,
    isPreview: Boolean = false
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val activity = LocalActivity.current

    // Hold landscape while the dashboard shows, so a mounted phone that tilts
    // mid-drive doesn't rotate and reload the layout. The portrait rotate
    // prompt stays free to turn.
    DisposableEffect(activity, isLandscape, isPreview) {
        if (activity == null || !isLandscape || isPreview) return@DisposableEffect onDispose {}
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        onDispose { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    if (!isLandscape) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "↺",
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Decorative: the prompt below says it.
                modifier = Modifier.clearAndSetSemantics {}
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.dashboard_rotate_prompt),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    // Set after the first swipe; null means "show what the route passed in".
    var swipedDashboardId by rememberSaveable { mutableStateOf<String?>(null) }
    var swipeCount by remember { mutableIntStateOf(0) }
    // Raised by a dash-app that has its own editor open (see WebDashView).
    var dashAppEditing by remember { mutableStateOf(false) }
    var switchedToName by remember { mutableStateOf("") }
    var nameOverlayVisible by remember { mutableStateOf(false) }
    val view = LocalView.current
    val drive = remember { DriveSnapshot() }
    LaunchedEffect(dashStateFlow) {
        dashStateFlow.collect {
            drive.speed = it.carState.egoSpeed
            drive.demo = it.dataSourceType == DataSourceType.DEMO
        }
    }

    val swipedDashboard = remember(swipedDashboardId) { dashboardById(swipedDashboardId) }
    val currentType = swipedDashboard?.type?.name?.lowercase() ?: dashboardType
    val currentUrl = swipedDashboard?.url ?: dashboardUrl

    val switchDashboard by rememberUpdatedState(fun(step: Int) {
        if (isPreview) return
        val dashboards = swipeableDashboards
        if (dashboards.size < 2 || currentType == DEV_RIVE_TYPE) return
        val currentIndex = dashboards.indexOfFirst { it.url == currentUrl }
        if (currentIndex < 0) return
        // A new layout to read while driving is a distraction, so switching
        // waits until the car stands still.
        if (drive.speed > 0f && !drive.demo) {
            switchedToName = context.getString(R.string.dashboard_stop_to_switch)
            swipeCount++
            return
        }
        val next = dashboards[(currentIndex + step + dashboards.size) % dashboards.size]
        swipedDashboardId = next.id
        switchedToName = context.getString(next.nameRes)
        swipeCount++
        saveSelectedDashboard(context, next)
    })

    LaunchedEffect(swipeCount) {
        if (swipeCount == 0) return@LaunchedEffect
        @Suppress("DEPRECATION")
        view.announceForAccessibility(switchedToName)
        nameOverlayVisible = true
        delay(1500)
        nameOverlayVisible = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Observe in the Initial pass so the WebView underneath keeps
            // receiving every touch; the swipe is recognized purely by
            // watching the first pointer travel between down and up.
            .pointerInput(dashAppEditing) {
                // While a dash-app's editor is open, dragging a widget must not
                // be read as a swipe to the next dashboard.
                if (dashAppEditing) return@pointerInput
                val threshold = 60.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    var last = down.position
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: return@awaitEachGesture
                        last = change.position
                        if (!change.pressed) break
                    }
                    val dx = last.x - down.position.x
                    val dy = last.y - down.position.y
                    if (abs(dx) > threshold && abs(dx) > abs(dy)) {
                        switchDashboard(if (dx < 0) 1 else -1)
                    }
                }
            }
    ) {
        // Keyed on the URL so a swipe tears down the old WebView and builds a
        // fresh one for the next dashboard.
        key(currentUrl) {
            when (currentType) {
                WEB_TYPE -> {
                    WebDashView(
                        modifier = Modifier.fillMaxSize(),
                        url = currentUrl,
                        scope = scope,
                        dashStateFlow = dashStateFlow,
                        onEditingChange = { editing -> dashAppEditing = editing }
                    )
                }
                "rive", DEV_RIVE_TYPE -> {
                    // A developer-loaded file has no manifest, so it always gets GPU Canvas.
                    val useGpuCanvas = currentType == DEV_RIVE_TYPE || riveDashboardRequiresGpuCanvas(currentUrl)
                    RiveDashView(
                        assetName = if (currentType == DEV_RIVE_TYPE) "" else currentUrl,
                        dashStateFlow = dashStateFlow,
                        onError = { message -> Log.d("Rive", message) },
                        fileUri = if (currentType == DEV_RIVE_TYPE) currentUrl else null,
                        useGpuCanvas = useGpuCanvas
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = nameOverlayVisible,
            enter = fadeIn(tween(durationMillis = 150)),
            exit = fadeOut(tween(durationMillis = 400)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 16.dp)
        ) {
            Text(
                text = switchedToName,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.Black.copy(alpha = 0.4f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        // The preview brings its own Close button.
        if (!isPreview) {
            DoneControl(
                canSwitch = swipeableDashboards.size > 1 && currentType != DEV_RIVE_TYPE,
                onSwitch = { step -> switchDashboard(step) },
                modifier = Modifier.align(Alignment.TopStart)
            )
        }
    }
}

// A round back button that fades out after a few seconds. It sits in the
// status bar row (hidden here), beside the camera, so it never covers the speed. Tapping the top start
// corner brings it back; only that corner is taken from the dashboard, whose
// own taps and long presses keep working everywhere else. With TalkBack on it
// stays, and carries the next/previous dashboard actions.
@Composable
private fun DoneControl(canSwitch: Boolean, onSwitch: (Int) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val touchExploration = remember {
        context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
    }
    val visibleMillis = LocalAccessibilityManager.current
        ?.calculateRecommendedTimeoutMillis(DONE_VISIBLE_MS, containsControls = true, containsText = true)
        ?: DONE_VISIBLE_MS
    var revealCount by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(revealCount) {
        visible = true
        delay(visibleMillis)
        visible = false
    }
    val nextLabel = stringResource(R.string.dashboard_next)
    val previousLabel = stringResource(R.string.dashboard_previous)

    // Only the sides: in landscape it keeps clear of the camera cutout.
    Box(modifier = modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
        AnimatedVisibility(
            visible = visible || touchExploration,
            enter = fadeIn(tween(durationMillis = 200)),
            exit = fadeOut(tween(durationMillis = 300))
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = Color.White,
                modifier = Modifier
                    .padding(start = 16.dp, top = 8.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { backDispatcher?.onBackPressed() }
                    .semantics {
                        role = Role.Button
                        if (canSwitch) {
                            customActions = listOf(
                                CustomAccessibilityAction(nextLabel) { onSwitch(1); true },
                                CustomAccessibilityAction(previousLabel) { onSwitch(-1); true }
                            )
                        }
                    }
                    .padding(12.dp)
            )
        }
        if (!visible && !touchExploration) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clickable(interactionSource = null, indication = null) { revealCount++ }
                    .clearAndSetSemantics {}
            )
        }
    }
}
