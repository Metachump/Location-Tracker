package family.tracker.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import family.tracker.core.PreviewMember

@Composable
internal fun FamilyMemberCard(
    member: PreviewMember, title: String, status: String, available: Boolean,
    stale: Boolean, active: Boolean, following: Boolean, onSelect: () -> Unit,
    details: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val tint = when {
        !available -> scheme.surfaceVariant
        stale -> Color(0xFF855E0A)
        member == PreviewMember.A -> Color(0xFF245BC1)
        else -> Color(0xFF087F78)
    }
    val action = if (active) "Recenter" else "Center"
    val touch = if (!available) Modifier else Modifier.clickable(
        onClickLabel = "$action ${title} on map", onClick = onSelect
    )
    Card(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { selected = active },
        colors = CardDefaults.cardColors(containerColor = if (active) scheme.secondaryContainer else scheme.surfaceContainer)
    ) {
        Row(Modifier.fillMaxWidth().then(touch).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = tint,
                contentColor = if (!available) scheme.onSurfaceVariant else Color.White) {
                Box(Modifier.sizeIn(minWidth = 42.dp, minHeight = 42.dp), contentAlignment = Alignment.Center) {
                    Text(member.name, style = MaterialTheme.typography.titleMedium)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = when {
                        !available -> scheme.surfaceVariant
                        stale -> scheme.errorContainer
                        else -> scheme.tertiaryContainer
                    }
                ) {
                    Text(status, Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge)
                }
                if (available) {
                    details()
                    Text(when {
                        following -> "Following · Recenter"
                        active -> "Selected · Recenter"
                        else -> "Center on map"
                    }, color = scheme.primary, style = MaterialTheme.typography.labelLarge)
                } else {
                    Text("Position and telemetry hidden", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
