package com.example.expensecalculator.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.util.Lang
import com.example.expensecalculator.util.Language
import com.example.expensecalculator.util.tr

/** Every language under its own name, so people find theirs whatever the app is showing now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguagePicker(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Picking a language opens the screen again, so this doesn't have to be state.
    val choice = Language.choice(context)
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(choice == null, { Language.choose(context, null) }, { Text(tr("Same as this phone")) })
        Lang.entries.forEach { l ->
            FilterChip(choice == l, { Language.choose(context, l) }, { Text(l.label) })
        }
    }
}
