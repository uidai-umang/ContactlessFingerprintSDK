// faceRdModule AAR was built against Mitra's :utility module and reads
// in.gov.uidai.pehchaan.utility.R.color.BackgroundPrimary (GraphicOverlay). Forward it to ours.
package `in`.gov.uidai.pehchaan.utility

object R {
    object color {
        @JvmField val BackgroundPrimary: Int = app.gov.uidai.capture.R.color.BackgroundPrimary
    }
}
