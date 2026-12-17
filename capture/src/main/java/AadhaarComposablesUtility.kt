// No package: faceRdModule AAR (FaceAuthPreviewActivity) links against these as
// root-package AadhaarComposablesUtilityKt.AadhaarBack / PillStepper (Mitra ships the same shim).

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.gov.uidai.registration.ui.theme.Colors
import app.gov.uidai.registration.ui.theme.Spacing

@Composable
fun AadhaarBack(
    onBackClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.S, vertical = Spacing.Xs)) {
        IconButton(onClick = onBackClick) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Colors.Brand.Blue,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun PillStepper(totalSteps: Int, currentStep: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.L),
        horizontalArrangement = Arrangement.spacedBy(Spacing.S),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(totalSteps) { index ->
            val color = when {
                index < currentStep - 1 -> Colors.Success.Main
                index == currentStep - 1 -> Colors.Brand.Blue
                else -> Colors.Border.Primary
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}
