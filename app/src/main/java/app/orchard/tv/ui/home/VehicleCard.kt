package app.orchard.tv.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.orchard.tv.R
import app.orchard.tv.system.VehicleTelemetry
import app.orchard.tv.ui.components.liquidGlass
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import java.util.Locale

/**
 * The car's numbers on Home, as a card at the side the clock is not: the battery's state of charge
 * on the left, the four tyre pressures beside it (VehicleTelemetry reads them; the card only shows
 * what answered, and a line whose DID is not known reads "—" rather than a made-up number).
 *
 * The card takes no focus: it is there to be glanced at, never pressed, so the top row keeps its
 * first tile.
 */
@Composable
fun VehicleCard(modifier: Modifier = Modifier) {
    val reading = VehicleTelemetry.reading
    val soc = reading.soc
    Row(
        modifier
            .liquidGlass(22.dp)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            BasicText(stringResource(R.string.vehicle_soc), style = Type.Caption)
            BasicText(
                if (soc == null) "—" else "${soc.toInt()}%",
                style = Type.Title.copy(color = if (soc != null && soc < 20f) Palette.Orange else Palette.Label),
            )
        }
        Spacer(Modifier.width(16.dp))
        // A hairline between the battery and the tyres, as Control Center's cards divide.
        Box(
            Modifier
                .width(1.dp)
                .height(32.dp)
                .drawBehind { drawRect(Palette.Hairline) },
        )
        Spacer(Modifier.width(16.dp))
        Column {
            BasicText(stringResource(R.string.vehicle_tp), style = Type.Caption)
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tyre(stringResource(R.string.vehicle_fl), reading.pressures.getOrNull(0))
                Tyre(stringResource(R.string.vehicle_fr), reading.pressures.getOrNull(1))
            }
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tyre(stringResource(R.string.vehicle_rl), reading.pressures.getOrNull(2))
                Tyre(stringResource(R.string.vehicle_rr), reading.pressures.getOrNull(3))
            }
        }
    }
}

@Composable
private fun Tyre(label: String, bar: Float?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, style = Type.Caption)
        Spacer(Modifier.width(4.dp))
        val low = bar != null && bar < 1.9f
        BasicText(
            bar?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
            style = Type.Callout.copy(color = if (low) Palette.Orange else Color.White.copy(alpha = 0.9f)),
        )
    }
}
