package app.gov.uidai.registration.ui.participant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gov.uidai.registration.data.remote.network.ApiResult
import app.gov.uidai.registration.model.participant.Participant
import app.gov.uidai.registration.model.participant.ParticipantError
import app.gov.uidai.registration.model.participant.ParticipantId
import app.gov.uidai.registration.model.participant.participantError
import app.gov.uidai.registration.usecase.ParticipantUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ParticipantIdUiState(
    val input: String = "",
    val isSubmitting: Boolean = false,
    /** Server / network outcome to show under the field, e.g. "This participant ID already exists". */
    val message: String? = null,
    /** Set once the participant is saved / found: the screen navigates on and consumes it. */
    val completedParticipant: Participant? = null
) {
    val normalized: String get() = ParticipantId.normalize(input)
    val isValid: Boolean get() = ParticipantId.isValid(normalized)
    /** Inline format hint, only once the operator has typed something. */
    val formatError: String? get() =
        if (input.isEmpty() || isValid) null else "Use 1–${ParticipantId.MAX_LENGTH} letters, digits, _ or -"
    val canSubmit: Boolean get() = isValid && !isSubmitting
}

/** Shared input handling of the two participant ID screens. */
abstract class ParticipantIdViewModel : ViewModel() {

    protected val _uiState = MutableStateFlow(ParticipantIdUiState())
    val uiState = _uiState.asStateFlow()

    fun onInputChange(value: String) {
        // Editing clears the last server message (e.g. 409) so the operator can try another ID.
        _uiState.update { it.copy(input = value.take(ParticipantId.MAX_LENGTH + 8), message = null) }
    }

    fun onCompletionHandled() {
        _uiState.update { it.copy(completedParticipant = null) }
    }

    protected fun submit(call: suspend (participantId: String) -> ApiResult<Participant>, onSuccess: () -> Unit = {}) {
        val state = _uiState.value
        if (!state.canSubmit) return
        _uiState.update { it.copy(isSubmitting = true, message = null) }
        viewModelScope.launch {
            when (val result = call(state.normalized)) {
                is ApiResult.Success -> {
                    onSuccess()
                    _uiState.update { it.copy(isSubmitting = false, completedParticipant = result.data) }
                }
                is ApiResult.Error -> _uiState.update {
                    it.copy(isSubmitting = false, message = result.participantError().toUserMessage())
                }
            }
        }
    }

    private fun ParticipantError.toUserMessage(): String = when (this) {
        is ParticipantError.AlreadyExists -> "This participant ID already exists"
        is ParticipantError.NotFound -> "Participant not found"
        is ParticipantError.Invalid -> "The server rejected this participant ID. Check it and try again."
        is ParticipantError.Network -> "Network error. Please check your connection and try again."
        is ParticipantError.Unexpected -> "Something went wrong (code ${httpCode ?: "-"}). Please try again."
    }
}

/**
 * New participant, after face auth. Scoped to the participant nav graph (face auth + this screen),
 * so it is shared by both destinations and cleared when the graph is popped.
 *
 * The face-auth reference ID is held here, in memory only: not in a route argument, a
 * SavedStateHandle, preferences, the UI state or logs. It is sent once, in the POST, and dropped
 * as soon as that POST succeeds (or when this ViewModel is cleared).
 */
@HiltViewModel
class ParticipantFlowViewModel @Inject constructor(
    private val participantUseCase: ParticipantUseCase
) : ParticipantIdViewModel() {

    private var referenceId: String? = null
    private var saved = false

    /**
     * True when there is no reference to save and nothing was saved yet: after process death
     * (nothing is persisted), the operator must face-auth again.
     */
    val needsFaceAuth: Boolean get() = referenceId == null && !saved

    fun onFaceAuthenticated(referenceId: String) {
        this.referenceId = referenceId
        saved = false
        _uiState.value = ParticipantIdUiState()
    }

    /**
     * After the resident lookup. The backend attaches the participant ID to the resident whose
     * resident_ref_id is the reference_id it gets, so save() sends this ref ID (current flow).
     */
    fun onResidentLookedUp(residentRefId: String) {
        referenceId = residentRefId
        saved = false
        _uiState.value = ParticipantIdUiState()
    }

    /** Save: POST /clf/v1/participants. On 409 the reference is kept so another ID can be tried. */
    fun save() {
        val reference = referenceId ?: return
        submit(
            call = { id -> participantUseCase.registerParticipant(id, reference) },
            onSuccess = {
                referenceId = null
                saved = true
            }
        )
    }

    override fun onCleared() {
        referenceId = null
        super.onCleared()
    }
}

/** Returning participant: GET /clf/v1/participants/{id}, no face auth. */
@HiltViewModel
class ReturningParticipantViewModel @Inject constructor(
    private val participantUseCase: ParticipantUseCase
) : ParticipantIdViewModel() {

    fun find() = submit(call = { id -> participantUseCase.findParticipant(id) })
}