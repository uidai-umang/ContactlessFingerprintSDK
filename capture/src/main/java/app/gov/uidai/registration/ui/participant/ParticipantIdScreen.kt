package app.gov.uidai.registration.ui.participant

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gov.uidai.registration.model.participant.Participant
import app.gov.uidai.registration.ui.theme.AppButton
import app.gov.uidai.registration.ui.theme.Colors
import app.gov.uidai.registration.ui.theme.Spacer
import app.gov.uidai.registration.ui.theme.Spacing

/**
 * New participant ID, shown after FaceAuthUiState.Success. [viewModel] must be the one scoped to
 * the participant nav graph (it holds the reference ID). Back leaves the whole flow.
 */
@Composable
fun ParticipantIdRoute(
    viewModel: ParticipantFlowViewModel,
    onNavigateUp: () -> Unit,
    onFaceAuthAgain: () -> Unit,
    onParticipantReady: (participant: Participant) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onNavigateUp)
    CompletionEffect(state.completedParticipant, viewModel::onCompletionHandled, onParticipantReady)

    ParticipantIdForm(
        title = "New participant",
        description = "Face authentication succeeded. Enter the participant ID for this resident.",
        submitText = "Save",
        state = state,
        onInputChange = viewModel::onInputChange,
        onSubmit = viewModel::save,
        onNavigateUp = onNavigateUp,
        // Nothing is persisted, so after process death the reference is gone: authenticate again.
        blockedMessage = if (!viewModel.needsFaceAuth) null
        else "Face authentication is no longer available. Please authenticate the resident again.",
        onBlockedAction = onFaceAuthAgain
    )
}

/** Returning participant: look up an existing participant ID, then go straight to capture. */
@Composable
fun ReturningParticipantRoute(
    onNavigateUp: () -> Unit,
    onParticipantReady: (participant: Participant) -> Unit,
    viewModel: ReturningParticipantViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CompletionEffect(state.completedParticipant, viewModel::onCompletionHandled, onParticipantReady)

    ParticipantIdForm(
        title = "Returning participant",
        description = "Enter the participant ID to continue finger capture.",
        submitText = "Continue",
        state = state,
        onInputChange = viewModel::onInputChange,
        onSubmit = viewModel::find,
        onNavigateUp = onNavigateUp
    )
}

@Composable
private fun CompletionEffect(
    participant: Participant?,
    onHandled: () -> Unit,
    onParticipantReady: (Participant) -> Unit
) {
    LaunchedEffect(participant) {
        participant?.let {
            onHandled()
            onParticipantReady(it)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ParticipantIdForm(
    title: String,
    description: String,
    submitText: String,
    state: ParticipantIdUiState,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onNavigateUp: () -> Unit,
    blockedMessage: String? = null,
    onBlockedAction: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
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
                .padding(Spacing.Xxl)
        ) {
            if (blockedMessage != null) {
                Text(blockedMessage, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                Spacer(Spacing.L)
                AppButton(text = "Authenticate again", onClick = onBlockedAction)
                return@Column
            }

            Text(description, style = MaterialTheme.typography.bodyLarge, color = Colors.Text.Primary)
            Spacer(Spacing.L)

            val error = state.formatError ?: state.message
            OutlinedTextField(
                value = state.input,
                onValueChange = onInputChange,
                label = { Text("Participant ID") },
                singleLine = true,
                enabled = !state.isSubmitting,
                isError = error != null,
                supportingText = { Text(error ?: "1–64 characters: letters, digits, _ or -") },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (state.canSubmit) onSubmit() }),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Spacing.L)

            AppButton(
                text = submitText,
                onClick = onSubmit,
                isLoading = state.isSubmitting,
                enabled = state.canSubmit
            )
        }
    }
}