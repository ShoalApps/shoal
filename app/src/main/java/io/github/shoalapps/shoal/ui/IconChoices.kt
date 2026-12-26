package io.github.shoalapps.shoal.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.IconChoice

/** The app icon in each colour, to choose the one on the home screen. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IconChoices(shapes: ListItemShapes) {
    val context = LocalContext.current
    val current = remember(IconChoice.picked) { IconChoice.picked ?: IconChoice.current(context) }
    Surface(shape = shapes.shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("App icon", style = MaterialTheme.typography.bodyLarge)
            Text("Changes once you leave Cuttle Apps. Some home screens move it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(Modifier.padding(top = 12.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IconChoice.entries.forEach { choice ->
                    val chosen = choice == current
                    Column(
                        Modifier.widthIn(min = 76.dp).clip(RoundedCornerShape(16.dp)).selectable(chosen, role = Role.RadioButton) { IconChoice.picked = choice }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier.size(64.dp).border(3.dp, if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                                .padding(6.dp).clip(CircleShape).background(colorResource(choice.background)),
                            contentAlignment = Alignment.Center,
                        ) {
                            // A launcher shows the middle two thirds of the drawing.
                            Image(painterResource(choice.foreground), null, Modifier.requiredSize(78.dp))
                        }
                        Text(choice.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
