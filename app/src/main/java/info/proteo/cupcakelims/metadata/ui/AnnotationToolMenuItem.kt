package info.proteo.cupcakelims.metadata.ui

import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState

@Composable
fun AnnotationToolMenuItem(include: Boolean, onIncludeChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text("Name Cupcake in the SDRF") },
        trailingIcon = { Checkbox(checked = include, onCheckedChange = null) },
        onClick = { onIncludeChange(!include) },
        modifier = Modifier
            .testTag("includeAnnotationToolToggle")
            .semantics { toggleableState = ToggleableState(include) }
    )
}
