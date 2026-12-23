package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ConversationEntity
import com.example.data.JarvisRepository
import com.example.data.MemoryEntity
import com.example.data.SkillEntity
import com.example.ui.components.GlassHudCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderCyan
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceCyan
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

@Composable
fun MemoryScreen(
    memories: List<MemoryEntity>,
    skills: List<SkillEntity>,
    conversations: List<ConversationEntity>,
    teachingActive: Boolean,
    recordedStepCount: Int,
    onAddMemory: (String, String, String, Boolean) -> Unit,
    onToggleMemoryConfirmed: (MemoryEntity) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onExportArchive: () -> Unit,
    onStartTeach: () -> Unit,
    onSaveTeach: (String, String) -> Unit,
    onReplaySkill: (SkillEntity) -> Unit,
    onDeleteSkill: (Long) -> Unit,
    onOpenConversation: (ConversationEntity) -> Unit = {},
    onConsolidateConversation: (ConversationEntity) -> Unit = {},
    onDeleteConversation: (Long) -> Unit
) {
    var selectedCategory by remember { mutableStateOf("All") }
    var showAddMemory by remember { mutableStateOf(false) }
    var showSaveSkill by remember { mutableStateOf(false) }

    val filtered = remember(memories, selectedCategory) {
        if (selectedCategory == "All") memories else memories.filter { it.category.equals(selectedCategory, true) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item(key = "memory_header") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Memory Centre", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                        Text("${memories.size} persistent records (Jaccard deduplicated)", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                    Row {
                        IconButton(onClick = onExportArchive, modifier = Modifier.testTag("export_archive_btn")) {
                            Icon(Icons.Default.Share, contentDescription = "Export JSON archive", tint = IceCyan)
                        }
                        IconButton(onClick = { showAddMemory = true }, modifier = Modifier.testTag("add_memory_btn")) {
                            Icon(Icons.Default.Add, contentDescription = "Add memory", tint = ElectricCyan)
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (listOf("All") + JarvisRepository.MEMORY_CATEGORIES).forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "no_memories") {
                GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                    Text(
                        "No memories stored in this category yet. Say \"Remember that...\" or tap +.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { mem ->
                GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(mem.category.uppercase(), IceCyan, showDot = false)
                            StatusPill(
                                if (mem.confirmed) "CONFIRMED" else "INFERRED",
                                if (mem.confirmed) EmeraldVerified else AmberWarning,
                                showDot = false
                            )
                        }
                        Row {
                            TextButton(onClick = { onToggleMemoryConfirmed(mem) }) {
                                Text(if (mem.confirmed) "MARK INF" else "CONFIRM", style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { onDeleteMemory(mem.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete memory", tint = CrimsonAlert)
                            }
                        }
                    }
                    Text(mem.content, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.padding(top = 4.dp))
                    if (mem.tags.isNotBlank()) {
                        Text("#${mem.tags}", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }

        // Teach Jarvis Skills
        item(key = "skills_card") {
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp), borderColor = if (teachingActive) CrimsonAlert else BorderCyan) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Teach Jarvis Skills", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            if (teachingActive) "Recording via Accessibility: $recordedStepCount steps captured"
                            else "${skills.size} saved automation flows",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (teachingActive) CrimsonAlert else TextMuted
                        )
                    }
                    if (teachingActive) {
                        Button(
                            onClick = { showSaveSkill = true },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert, contentColor = OledBlack)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop recording")
                            Spacer(Modifier.width(4.dp))
                            Text("SAVE", style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onStartTeach,
                            border = BorderStroke(1.dp, ElectricCyan)
                        ) {
                            Icon(Icons.Default.FiberManualRecord, contentDescription = "Record", tint = CrimsonAlert)
                            Spacer(Modifier.width(4.dp))
                            Text("RECORD", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                skills.forEach { sk ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sk.name, style = MaterialTheme.typography.titleSmall, color = IceCyan)
                            Text("${sk.description.ifBlank { sk.targetPackage }} • Used ${sk.useCount}x", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        IconButton(onClick = { onReplaySkill(sk) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Replay ${sk.name}", tint = EmeraldVerified)
                        }
                        IconButton(onClick = { onDeleteSkill(sk.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete ${sk.name}", tint = CrimsonAlert)
                        }
                    }
                }
            }
        }

        // Conversations Archive
        item(key = "conv_header") {
            Text(
                "Conversations Archive (${conversations.size})",
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan,
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
            )
        }
        items(conversations.take(15), key = { it.id }) { conv ->
            GlassHudCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(conv.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 1)
                        Text("${conv.specialistMode} • tap Resume to continue", style = MaterialTheme.typography.labelSmall, color = IceCyan)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onOpenConversation(conv) }) {
                            Text("RESUME", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                        }
                        TextButton(onClick = { onConsolidateConversation(conv) }) {
                            Text("DISTILL", style = MaterialTheme.typography.labelSmall, color = EmeraldVerified)
                        }
                        IconButton(onClick = { onDeleteConversation(conv.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete conversation", tint = CrimsonAlert.copy(alpha = 0.8f))
                        }
                    }
                }
            }
        }
    }

    if (showAddMemory) {
        var category by remember { mutableStateOf("Preference") }
        var content by remember { mutableStateOf("") }
        var tags by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddMemory = false },
            title = { Text("Add Persistent Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        JarvisRepository.MEMORY_CATEGORIES.forEach { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Memory Content") })
                    OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (content.isNotBlank()) {
                        onAddMemory(category, content, tags, true)
                        showAddMemory = false
                    }
                }) { Text("SAVE", color = ElectricCyan) }
            },
            dismissButton = { TextButton(onClick = { showAddMemory = false }) { Text("CANCEL") } }
        )
    }

    if (showSaveSkill) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveSkill = false },
            title = { Text("Save Recorded Skill") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$recordedStepCount steps captured.", style = MaterialTheme.typography.bodySmall, color = IceCyan)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Skill Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveTeach(name.ifBlank { "Custom Skill" }, desc)
                    showSaveSkill = false
                }) { Text("SAVE SKILL", color = EmeraldVerified) }
            },
            dismissButton = { TextButton(onClick = { showSaveSkill = false }) { Text("CANCEL") } }
        )
    }
}
