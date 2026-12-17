// Resource-only shim for the faceRdModule AAR. The AAR was built against Mitra's :utility
// module and reads in.gov.uidai.pehchaan.utility.R.color.*; AGP only emits that R class for a
// module whose namespace matches, so this library exists purely to own that namespace.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "in.gov.uidai.pehchaan.utility"
    compileSdk = 36

    defaultConfig {
        minSdk = 28
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
