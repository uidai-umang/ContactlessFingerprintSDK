package app.gov.uidai.face.model

/**
 * Successful resident face auth. [referenceId] is the code from UIDAI's AuthRes for this PID
 * authentication, returned to us by the AUA service.
 */
data class FaceAuthResult(val referenceId: String)
