package app.gov.uidai.face.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gov.uidai.face.capture.FaceCaptureWindowGuard
import app.gov.uidai.registration.ui.theme.AppButton
import app.gov.uidai.registration.ui.theme.Colors
import app.gov.uidai.registration.ui.theme.Spacer
import app.gov.uidai.registration.ui.theme.Spacing

private const val UID_LENGTH = 12

/**
 * Resident face auth (FaceAuth SDK, PID-only). The Aadhaar number lives only in this
 * composition: plain remember (not rememberSaveable), cleared on success.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FaceAuthScreen(
    onNavigateUp: () -> Unit,
    onAuthenticated: (referenceId: String) -> Unit,
    viewModel: FaceAuthViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var uid by remember { mutableStateOf("") }

    SecureWindowEffect()

    LaunchedEffect(uiState) {
        if (uiState is FaceAuthUiState.Success) uid = ""
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.authenticate(uid) else viewModel.onCameraPermissionDenied()
    }
    val start = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) viewModel.authenticate(uid)
        else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Face auth (resident)") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.Xxl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val busy = uiState.isBusy

            OutlinedTextField(
                value = uid,
                onValueChange = { input -> uid = input.filter(Char::isDigit).take(UID_LENGTH) },
                label = { Text("Aadhaar number") },
                singleLine = true,
                enabled = !busy,
                visualTransformation = AadhaarMaskTransformation,
                // NumberPassword: no suggestions, no keyboard learning of the number.
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Spacing.L)

            FaceAuthStatus(uiState)

            Spacer(Spacing.L)

            when (val state = uiState) {
                is FaceAuthUiState.Success -> AppButton(
                    text = "Continue",
                    onClick = { onAuthenticated(state.referenceId) }
                )

                is FaceAuthUiState.Error -> {
                    if (state.retryable) {
                        AppButton(text = "Retry", onClick = start, enabled = uid.length == UID_LENGTH)
                        Spacer(Spacing.S)
                    }
                    AppButton(
                        text = "Set up device again",
                        onClick = viewModel::setUpDeviceAgain,
                        isOutlined = true
                    )
                }

                else -> AppButton(
                    text = "Start",
                    icon = Icons.Default.Face,
                    onClick = start,
                    isLoading = busy,
                    enabled = !busy && uid.length == UID_LENGTH
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.FaceAuthStatus(state: FaceAuthUiState) {
    val text = when (state) {
        FaceAuthUiState.Idle -> "Enter the resident's Aadhaar number, then start face capture."
        FaceAuthUiState.SettingUpDevice -> "Setting up this device with UIDAI..."
        FaceAuthUiState.Capturing -> "Capturing face..."
        FaceAuthUiState.Authenticating -> "Authenticating..."
        is FaceAuthUiState.Success -> "Authenticated. Reference ID: ${state.referenceId}"
        is FaceAuthUiState.Error -> "${errorText(state.code)} (${state.code})"
    }
    val color = when (state) {
        is FaceAuthUiState.Error -> MaterialTheme.colorScheme.error
        else -> Colors.Text.Primary
    }
    if (state.isBusy) {
        CircularProgressIndicator()
        Spacer(Spacing.S)
    }
    Text(text = text, style = MaterialTheme.typography.bodyLarge, color = color)
}

private fun errorText(code: String): String = when (code) {
    "INVALID_UID" -> "Enter a valid 12-digit Aadhaar number."
    "LIVENESS_FAILED" -> "Liveness check failed. Look directly at the camera and try again."
    "CAMERA_PERMISSION" -> "Camera permission is required for face authentication."
    "CAMERA_ERROR" -> "Camera error. Check the camera works in other apps, then retry."
    "CANCELLED" -> "Face capture was cancelled."
    "TOKEN_EXPIRED", "PID_ENCRYPTION_FAILED" -> "Device registration needs to be renewed. Set up the device again."
    "SDK_NOT_INITIALISED" -> "The face SDK is not ready. Try again."
    "ATTESTATION_FAILED", "DEVICE_NOT_SUPPORTED" -> "This device cannot be used for face authentication."
    "SDK_UNAVAILABLE" -> "Face authentication is not available in this build yet."
    "APPROVAL_API_NOT_CONFIGURED", "PID_AUTH_API_NOT_CONFIGURED" -> "Face authentication backend is not configured yet."
    else -> "Face authentication failed."
}

/** FLAG_SECURE while this screen is shown (capture and result). */
@Composable
private fun SecureWindowEffect() {
    val window = LocalContext.current.findActivity()?.window
    DisposableEffect(window) {
        val release = window?.let(FaceCaptureWindowGuard::secure)
        onDispose { release?.invoke() }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Masks digits 1-8 (only the last 4 of a full number show); same length, so offsets map 1:1. */
private object AadhaarMaskTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val masked = text.text.mapIndexed { i, c -> if (i < UID_LENGTH - 4) '•' else c }.joinToString("")
        return TransformedText(AnnotatedString(masked), OffsetMapping.Identity)
    }
}
