package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.plugins.memory.MemoryItem
import com.vexora.assistant.core.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MemoryScreen(
    entries: List<MemoryItem>,
    onBack: () -> Unit,
    onSearch: (String) -> Unit,
    onEdit: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteAll: () -> Unit,
    onSync: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<MemoryItem?>(null) }
    var editText by remember { mutableStateOf("") }
    var confirmAll by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<MemoryItem?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().background(VexoraColors.Background)) {
        LazyColumn(
            Modifier.widthIn(max = minOf(maxWidth, 760.dp)).fillMaxSize().align(Alignment.TopCenter)
                .padding(horizontal = VexoraSpacing.ScreenHorizontal),
            contentPadding = PaddingValues(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ScreenHeader("Memory", "Phone-first saved memories", onBack) }
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it; onSearch(it) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search by words or date") },
                    leadingIcon = { Icon(Icons.Default.Search, null) }
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onSync, modifier = Modifier.weight(1f)) { Text("Sync now") }
                    OutlinedButton(onClick = { confirmAll = true }, enabled = true, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Delete, null); Spacer(Modifier.width(5.dp)); Text("Sab delete")
                    }
                }
            }
            if (entries.isEmpty()) {
                item { Text("Abhi koi memory nahi mili. Chat mein “Yaad rakho ke…” keh kar save karein.", color = VexoraColors.TextSecondary) }
            } else {
                items(entries, key = { it.id }) { item ->
                    SectionCard {
                        Text(
                            SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()).format(Date(item.createdAt)),
                            color = VexoraColors.Cyan, fontSize = 10.sp
                        )
                        Text(item.category.uppercase(), color = VexoraColors.TextSecondary, fontSize = 10.sp)
                        Spacer(Modifier.height(5.dp))
                        Text(item.content, color = VexoraColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            IconButton(onClick = { editing = item; editText = item.content }) { Icon(Icons.Default.Edit, "Edit", tint = VexoraColors.Cyan) }
                            IconButton(onClick = { confirmDelete = item }) { Icon(Icons.Default.Delete, "Delete", tint = VexoraColors.Cyan) }
                        }
                    }
                }
            }
        }
    }

    editing?.let { item ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit memory") },
            text = { OutlinedTextField(editText, { editText = it }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { onEdit(item.id, editText); editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
    confirmDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete memory?") },
            text = { Text("Yeh memory delete ho jayegi aur cloud par bhi sync hogi.") },
            confirmButton = { TextButton(onClick = { onDelete(item.id); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }
    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("Sab memories delete karein?") },
            text = { Text("Tamam memories phone aur cloud dono se delete mark hongi. Is action ko confirm karein.") },
            confirmButton = { TextButton(onClick = { onDeleteAll(); confirmAll = false }) { Text("Sab delete karo") } },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Cancel") } }
        )
    }
}
