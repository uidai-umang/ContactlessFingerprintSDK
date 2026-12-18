package app.gov.uidai.face.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gov.uidai.face.config.FaceConfig
import app.gov.uidai.face.data.remote.network.GatewayError
import app.gov.uidai.face.usecase.FaceRegistrationUseCase
import app.gov.uidai.registration.data.remote.network.ApiResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface FaceRegistrationUiState {
    data object Idle : FaceRegistrationUiState
    data object SendingOtp : FaceRegistrationUiState
    data class AwaitingOtp(val otpTxnId: String) : FaceRegistrationUiState
    data object Registering : FaceRegistrationUiState
    data class Registered(val hasModelKeys: Boolean) : FaceRegistrationUiState
    data class Error(val message: String, val code: Int?, val requestId: String?) : FaceRegistrationUiState
}

@HiltViewModel
class FaceRegistrationViewModel @Inject constructor(
    private val faceRegistrationUseCase: FaceRegistrationUseCase,
    private val config: FaceConfig
) : ViewModel() {

    /** True when the OTP is submitted automatically (debug + staging), so no SMS listener is needed. */
    val autoSubmitsOtp: Boolean get() = config.stagingOtp != null

    private val _uiState = MutableStateFlow<FaceRegistrationUiState>(FaceRegistrationUiState.Idle)
    val uiState = _uiState.asStateFlow()

    // DEVICEREGISTRATION needs the UID again; kept only between sendOtp and the OTP, never in state.
    private var pendingUid: String? = null

    fun sendOtp(uid: String, mobile: String) {
        if (_uiState.value is FaceRegistrationUiState.SendingOtp ||
            _uiState.value is FaceRegistrationUiState.Registering
        ) return
        pendingUid = uid
        _uiState.update { FaceRegistrationUiState.SendingOtp }
        viewModelScope.launch {
            when (val result = faceRegistrationUseCase.sendOtp(uid, mobile)) {
                is ApiResult.Success -> {
                    _uiState.update { FaceRegistrationUiState.AwaitingOtp(result.data.txnId) }
                    config.stagingOtp?.let(::onOtpReceived)
                }
                is ApiResult.Error -> fail(result)
            }
        }
    }

    fun onOtpReceived(otp: String) {
        val awaiting = _uiState.value as? FaceRegistrationUiState.AwaitingOtp ?: return
        val uid = pendingUid ?: return
        _uiState.update { FaceRegistrationUiState.Registering }
        viewModelScope.launch {
            val result = faceRegistrationUseCase.register(uid, otp, awaiting.otpTxnId)
            pendingUid = null
            when (result) {
                is ApiResult.Success -> _uiState.update {
                    FaceRegistrationUiState.Registered(result.data.hasModelKeys)
                }
                is ApiResult.Error -> fail(result)
            }
        }
    }

    fun onOtpError(message: String) {
        val state = _uiState.value
        if (state !is FaceRegistrationUiState.SendingOtp && state !is FaceRegistrationUiState.AwaitingOtp) return
        pendingUid = null
        _uiState.update { FaceRegistrationUiState.Error(message, code = null, requestId = null) }
    }

    fun reset() {
        pendingUid = null
        _uiState.update { FaceRegistrationUiState.Idle }
    }

    private fun fail(error: ApiResult.Error) {
        pendingUid = null
        _uiState.update {
            FaceRegistrationUiState.Error(
                message = error.message,
                code = error.code,
                requestId = (error.errorData as? GatewayError)?.requestId
            )
        }
    }
}
