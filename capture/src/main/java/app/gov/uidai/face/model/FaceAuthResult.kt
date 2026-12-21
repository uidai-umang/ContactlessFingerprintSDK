package app.gov.uidai.face.model

/** Successful resident face auth. [referenceId] comes from the PID-auth API. */
data class FaceAuthResult(val referenceId: String)
