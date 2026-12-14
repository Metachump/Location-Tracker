package family.tracker.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import family.tracker.core.DemoMoment

@Composable
internal fun TripDiagram(trip: List<DemoMoment>, cursor: Int) {
    val colors = MaterialTheme.colorScheme
    val route = trip.joinToString(" to ") { (it.stop + 1).toString() }
    Canvas(Modifier.fillMaxWidth().height(180.dp).semantics {
        contentDescription = "Fictional stops $route. B at stop ${trip[cursor].stop + 1}."
    }) {
        drawRoundRect(colors.surfaceVariant, cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()))
        fun position(moment: DemoMoment): Offset {
            val p = moment.point
            return Offset(size.width * (.20f + .60f * ((p.x - .48) / .25).toFloat()),
                size.height * (.20f + .60f * ((p.y - .48) / .28).toFloat()))
        }
        for (i in 1..trip.lastIndex) {
            drawLine(if (i <= cursor) colors.primary else colors.outline,
                position(trip[i - 1]), position(trip[i]), 5.dp.toPx(), StrokeCap.Round)
        }
        trip.forEach { drawCircle(colors.onSurfaceVariant, 6.dp.toPx(), position(it)) }
        val center = position(trip[cursor])
        drawCircle(colors.primary, 14.dp.toPx(), center)
        drawCircle(colors.onPrimary, 7.dp.toPx(), center)
    }
}
