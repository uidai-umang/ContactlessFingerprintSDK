package app.gov.uidai.face.ui

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gov.uidai.face.model.FaceAuthError
import app.gov.uidai.face.model.faceAuthError
import app.gov.uidai.face.usecase.DeviceSetupUseCase
import app.gov.uidai.face.usecase.FaceAuthStep
import app.gov.uidai.face.usecase.FaceAuthUseCase
import app.gov.uidai.registration.data.remote.network.ApiResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface FaceAuthUiState {
    data object Idle : FaceAuthUiState
    data object SettingUpDevice : FaceAuthUiState
    data object Capturing : FaceAuthUiState
    data object Authenticating : FaceAuthUiState
    data class Success(val referenceId: String) : FaceAuthUiState
    /** [step]: the failing device-setup step, if any; shown in debug builds only. */
    data class Error(val code: String, val retryable: Boolean, val step: String? = null) : FaceAuthUiState
}

val FaceAuthUiState.isBusy: Boolean
    get() = this is FaceAuthUiState.SettingUpDevice ||
        this is FaceAuthUiState.Capturing ||
        this is FaceAuthUiState.Authenticating

/** The UID and Activity are only ever call arguments here: never held in state, saved state or logs. */
@HiltViewModel
class FaceAuthViewModel @Inject constructor(
    private val faceAuthUseCase: FaceAuthUseCase,
    private val deviceSetupUseCase: DeviceSetupUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<FaceAuthUiState>(FaceAuthUiState.Idle)
    val uiState = _uiState.asStateFlow()

    /** [activity] starts the SDK's capture screen. */
    fun authenticate(activity: Activity, uid: String) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            val result = faceAuthUseCase.authenticate(activity, uid) { step -> _uiState.value = step.toUiState() }
            _uiState.value = when (result) {
                is ApiResult.Success -> FaceAuthUiState.Success(result.data.referenceId)
                is ApiResult.Error -> result.faceAuthError().toUiState()
            }
        }
    }

    /** "Set up device again": forced re-registration, then back to Idle for a new attempt. */
    fun setUpDeviceAgain() {
        if (_uiState.value.isBusy) return
        _uiState.value = FaceAuthUiState.SettingUpDevice
        viewModelScope.launch {
            _uiState.value = when (val result = deviceSetupUseCase.ensureReady(forceRegistration = true)) {
                is ApiResult.Success -> FaceAuthUiState.Idle
                is ApiResult.Error -> result.faceAuthError().toUiState()
            }
        }
    }

    fun onCameraPermissionDenied() {
        _uiState.value = FaceAuthError.CameraPermission().toUiState()
    }

    private fun FaceAuthStep.toUiState(): FaceAuthUiState = when (this) {
        FaceAuthStep.SETTING_UP_DEVICE -> FaceAuthUiState.SettingUpDevice
        FaceAuthStep.CAPTURING -> FaceAuthUiState.Capturing
        FaceAuthStep.AUTHENTICATING -> FaceAuthUiState.Authenticating
    }

    private fun FaceAuthError.toUiState() = FaceAuthUiState.Error(code = code, retryable = retryable, step = step)
}
