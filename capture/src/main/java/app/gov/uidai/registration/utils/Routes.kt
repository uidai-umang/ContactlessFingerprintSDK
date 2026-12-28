package app.gov.uidai.registration.utils

import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.navArgument
import app.gov.uidai.registration.model.resident.ResidentInput

sealed class Routes(val route: String) {

    data object RegisterOperator : Routes(PATH_REGISTER_OPERATOR)

    data object UidEntry : Routes(PATH_UID_ENTRY)

    data object Consent :
        Routes("$PATH_CONSENT/{$ARG_REF_ID}/{$ARG_DOB}/{$ARG_GENDER}") {
        fun createRoute(resident: ResidentInput) =
            "$PATH_CONSENT/${resident.refId}/${resident.dob}/${resident.gender}"
    }

    data object DebugSettings : Routes(PATH_DEBUG_SETTINGS)

    data object CaptureMethod :
        Routes("$PATH_CAPTURE_METHOD/{$ARG_REF_ID}/{$ARG_DOB}/{$ARG_GENDER}") {
        fun createRoute(resident: ResidentInput) =
            "$PATH_CAPTURE_METHOD/${resident.refId}/${resident.dob}/${resident.gender}"
    }

    // Capture loop: renders the active capture of RegistrationViewModel's
    // sequence (single-finger or slap camera) and pops back when it ends.
    data object CaptureLoop : Routes(PATH_CAPTURE_LOOP)

    data object Registration :
        Routes("$PATH_REGISTRATION/{$ARG_REF_ID}/{$ARG_DOB}/{$ARG_GENDER}") {
        fun createRoute(resident: ResidentInput) =
            "$PATH_REGISTRATION/${resident.refId}/${resident.dob}/${resident.gender}"
    }

    // Placeholder if/when this screen gets rebuilt — not wired into
    // MainActivity's NavHost yet.
    data object UserInfo : Routes("$PATH_USER_INFO/{$ARG_UID_HASH}") {
        fun createRoute(uidHash: String) = "$PATH_USER_INFO/$uidHash"
    }

    data object Dashboard : Routes("$PATH_DASHBOARD/{$ARG_OPERATOR_ID}") {
        fun createRoute(operatorId: String) = "$PATH_DASHBOARD/$operatorId"
    }

    // No arguments: the Aadhaar number is typed on the screen, never put in a route.
    data object FaceAuth : Routes(PATH_FACE_AUTH)

    // Nested graph: FaceAuth -> ParticipantResident -> (ParticipantConsent) -> ParticipantId.
    // Its ParticipantFlowViewModel holds the reference ID in memory, so no route here carries it.
    data object ParticipantGraph : Routes(PATH_PARTICIPANT_GRAPH)

    // After face auth: resident ref ID, DOB and gender (resident lookup).
    data object ParticipantResident : Routes(PATH_PARTICIPANT_RESIDENT)

    // Only when the looked-up resident hasn't consented yet.
    data object ParticipantConsent : Routes(PATH_PARTICIPANT_CONSENT)

    data object ParticipantId : Routes(PATH_PARTICIPANT_ID)

    data object ReturningParticipant : Routes(PATH_RETURNING_PARTICIPANT)

    // Finger capture for the current participant (set on RegistrationViewModel before navigating).
    data object ParticipantCapture : Routes(PATH_PARTICIPANT_CAPTURE)

    companion object {
        private const val PATH_REGISTER_OPERATOR = "register_operator"
        private const val PATH_UID_ENTRY = "uid_entry"
        private const val PATH_CONSENT = "consent"
        private const val PATH_DEBUG_SETTINGS = "debug_settings"
        private const val PATH_CAPTURE_METHOD = "capture_method"
        private const val PATH_REGISTRATION = "registration"
        private const val PATH_CAPTURE_LOOP = "capture_loop"
        private const val PATH_USER_INFO = "user_info"
        private const val PATH_DASHBOARD = "dashboard"
        private const val PATH_FACE_AUTH = "face_auth"
        private const val PATH_PARTICIPANT_GRAPH = "participant_graph"
        private const val PATH_PARTICIPANT_RESIDENT = "participant_resident"
        private const val PATH_PARTICIPANT_CONSENT = "participant_consent"
        private const val PATH_PARTICIPANT_ID = "participant_id"
        private const val PATH_RETURNING_PARTICIPANT = "returning_participant"
        private const val PATH_PARTICIPANT_CAPTURE = "participant_capture"
        const val ARG_UID_HASH = "uidHash"
        const val ARG_OPERATOR_ID = "operatorId"
        const val ARG_REF_ID = "refId"
        const val ARG_DOB = "dob"
        const val ARG_GENDER = "gender"
    }
}

val residentNavArguments: List<NamedNavArgument> = listOf(
    navArgument(Routes.ARG_REF_ID) { type = NavType.StringType },
    navArgument(Routes.ARG_DOB) { type = NavType.StringType },
    navArgument(Routes.ARG_GENDER) { type = NavType.StringType }
)

fun NavBackStackEntry.residentInput() = ResidentInput(
    refId = arguments?.getString(Routes.ARG_REF_ID).orEmpty(),
    dob = arguments?.getString(Routes.ARG_DOB).orEmpty(),
    gender = arguments?.getString(Routes.ARG_GENDER).orEmpty()
)