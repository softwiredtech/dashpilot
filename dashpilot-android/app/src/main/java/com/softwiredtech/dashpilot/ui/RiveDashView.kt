package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import app.rive.ExperimentalDeferredRendering
import app.rive.Fit
import app.rive.Result
import app.rive.Rive
import app.rive.RiveFile
import app.rive.RiveFileSource
import app.rive.ViewModelSource
import app.rive.rememberDeferredRiveWorker
import app.rive.rememberRiveFile
import app.rive.rememberRiveWorkerOrNull
import app.rive.rememberViewModelInstance
import app.rive.runtime.kotlin.core.ViewModel.PropertyDataType
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datamodel.dash.dashValues
import kotlinx.coroutines.flow.Flow

private const val DASH_VIEW_MODEL = "DashViewModel"
private const val ARTBOARD_HEIGHT = 1080f

@Composable
fun RiveDashView(
    assetName: String,
    dashStateFlow: Flow<DashState>,
    onError: ((message: String) -> Unit),
    fileUri: String? = null,
    useGpuCanvas: Boolean = false
) {
    // Bumped by Try Again to load the file afresh.
    var attempt by remember { mutableIntStateOf(0) }
    key(attempt) {
        RiveDashContent(assetName, dashStateFlow, onError, fileUri, useGpuCanvas, onRetry = { attempt++ })
    }
}

@OptIn(ExperimentalDeferredRendering::class)
@Composable
private fun RiveDashContent(
    assetName: String,
    dashStateFlow: Flow<DashState>,
    onError: ((message: String) -> Unit),
    fileUri: String?,
    useGpuCanvas: Boolean,
    onRetry: () -> Unit
) {
    // The app is dark-only (iOS forces dark too), so do not follow the system setting.
    val systemDarkMode = true
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(if (systemDarkMode) Color.Black else Color.White)
    ) {
        val fit = Fit.Layout(constraints.maxHeight / ARTBOARD_HEIGHT)
        val context = LocalContext.current
        // GPU Canvas content only renders on a deferred worker.
        val errorState = remember { mutableStateOf<Throwable?>(null) }
        val riveWorker = if (useGpuCanvas) rememberDeferredRiveWorker() else rememberRiveWorkerOrNull(errorState)
        if (riveWorker == null) {
            onError(errorState.value.toString())
            DashLoadFailed(onRetry)
            return@BoxWithConstraints
        }

        val riveSource = remember(assetName, fileUri) {
            if (!fileUri.isNullOrEmpty()) {
                try {
                    val bytes = context.contentResolver.openInputStream(fileUri.toUri())?.use { it.readBytes() }
                    if (bytes != null) RiveFileSource.Bytes(bytes) else null
                } catch (e: Exception) {
                    null
                }
            } else {
                val resId = context.resources.getIdentifier(assetName, "raw", context.packageName)
                RiveFileSource.RawRes(resId, context.resources)
            }
        }

        if (riveSource == null) {
            onError("Failed to read rive file from: $fileUri")
            DashLoadFailed(onRetry)
            return@BoxWithConstraints
        }

        when (val riveFile = rememberRiveFile(riveSource, riveWorker)) {
            is Result.Loading -> LoadingIndicator(systemDarkMode)
            is Result.Error -> {
                onError(riveFile.throwable.toString())
                DashLoadFailed(onRetry)
            }
            is Result.Success -> {
                val file = riveFile.value
                val properties by produceState<Map<String, PropertyDataType>?>(null, file) {
                    value = runCatching {
                        if (DASH_VIEW_MODEL in file.getViewModelNames()) {
                            file.getViewModelProperties(DASH_VIEW_MODEL).associate { it.name to it.type }
                        } else {
                            emptyMap()
                        }
                    }.getOrDefault(emptyMap())
                }
                when {
                    properties == null -> LoadingIndicator(systemDarkMode)
                    properties!!.isEmpty() -> {
                        onError("No $DASH_VIEW_MODEL in this file")
                        Rive(file, fit = fit)
                    }
                    else -> BoundRive(file, properties!!, dashStateFlow, fit, systemDarkMode)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.LoadingIndicator(darkMode: Boolean) {
    CircularProgressIndicator(
        color = if (darkMode) Color.White else Color.Black,
        modifier = Modifier.align(Alignment.Center)
    )
}

@Composable
private fun BoundRive(
    file: RiveFile,
    properties: Map<String, PropertyDataType>,
    dashStateFlow: Flow<DashState>,
    fit: Fit,
    systemDarkMode: Boolean,
) {
    val vmi = rememberViewModelInstance(file, ViewModelSource.Named(DASH_VIEW_MODEL).defaultInstance())
    Rive(file, viewModelInstance = vmi, fit = fit)

    LaunchedEffect(vmi, properties, dashStateFlow, systemDarkMode) {
        // Appearance must update even when no vehicle telemetry is arriving.
        if (properties["darkMode"] == PropertyDataType.BOOLEAN) {
            vmi.setBoolean("darkMode", systemDarkMode)
        }
        dashStateFlow.collect { state ->
            for ((name, value) in state.dashValues(systemDarkMode)) {
                when (properties[name]) {
                    PropertyDataType.NUMBER -> (value as? Float)?.let { vmi.setNumber(name, it) }
                    PropertyDataType.BOOLEAN -> (value as? Boolean)?.let { vmi.setBoolean(name, it) }
                    PropertyDataType.STRING -> vmi.setString(name, value.toString())
                    PropertyDataType.COLOR -> (value as? Int)?.let { vmi.setColor(name, it) }
                    else -> {}
                }
            }
        }
    }
}
