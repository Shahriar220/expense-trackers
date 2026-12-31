package com.example.expensecalculator.ui.categories

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.Category
import com.example.expensecalculator.data.DefaultCategories
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.CategoryBadge
import com.example.expensecalculator.ui.components.SectionTitle
import com.example.expensecalculator.ui.components.categoryIcon
import java.util.UUID
import com.example.expensecalculator.util.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val b = book ?: return
    var editing by remember { mutableStateOf<Category?>(null) }

    editing?.let { c ->
        CategoryDialog(c, onSave = { vm.saveCustomCategory(it); editing = null },
            onDelete = { vm.deleteCustomCategory(c); editing = null }, onDismiss = { editing = null })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Categories")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = Category("c_" + UUID.randomUUID().toString().take(8), "", "label", DefaultCategories.pickableColors[4], custom = true) },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text(tr("New category")) },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = 96.dp)) {
            if (b.customCategories.isNotEmpty()) {
                item { SectionTitle(tr("Custom (shared with {0})", b.name)) }
                items(b.customCategories, key = { it.id }) { c -> CatRow(c) { editing = c } }
            }
            item { SectionTitle(tr("Expense")) }
            items(DefaultCategories.expense, key = { it.id }) { c -> CatRow(c, null) }
            item { SectionTitle(tr("Income")) }
            items(DefaultCategories.income, key = { it.id }) { c -> CatRow(c, null) }
        }
    }
}

@Composable
private fun CatRow(c: Category, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryBadge(c, 36.dp)
        Spacer(Modifier.width(12.dp))
        Text(c.label, Modifier.weight(1f))
        if (c.forIncome) Text(tr("Income"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryDialog(cat: Category, onSave: (Category) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(cat.name) }
    var icon by remember { mutableStateOf(cat.icon) }
    var color by remember { mutableStateOf(cat.color) }
    var income by remember { mutableStateOf(cat.forIncome) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (cat.name.isBlank()) tr("New category") else tr("Edit category")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge(cat.copy(icon = icon, color = color), 48.dp)
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(name, { name = it }, label = { Text(tr("Name")) }, singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!income, { income = false }, { Text(tr("Expense")) })
                    FilterChip(income, { income = true }, { Text(tr("Income")) })
                }
                Text(tr("Icon"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DefaultCategories.pickableIcons.forEach { k ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape)
                                .background(if (k == icon) Color(color).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { icon = k },
                            contentAlignment = Alignment.Center,
                        ) { Icon(categoryIcon(k), null, tint = if (k == icon) Color(color) else MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Text(tr("Color"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DefaultCategories.pickableColors.forEach { col ->
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(Color(col))
                                .then(if (col == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { color = col }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(cat.copy(name = name.trim(), icon = icon, color = color, forIncome = income)) }, enabled = name.isNotBlank()) {
                Text(tr("Save"))
            }
        },
        dismissButton = {
            Row {
                if (cat.name.isNotBlank()) IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, tr("Delete"), tint = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
            }
        },
    )
}
