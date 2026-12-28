package com.simplecalendar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarEvent(
    val id: Long,
    val date: String,
    val title: String,
    val time: String,
    val note: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("simple_calendar", MODE_PRIVATE)
        setContent {
            var darkMode by remember { mutableStateOf(prefs.getBoolean("dark_mode", false)) }
            var events by remember {
                mutableStateOf(loadEvents(prefs.getString("events", "[]") ?: "[]"))
            }
            fun saveEvents(updated: List<CalendarEvent>) {
                events = updated
                prefs.edit().putString("events", eventsToJson(updated)).apply()
            }
            MaterialTheme(colorScheme = if (darkMode) darkColorScheme() else lightColorScheme()) {
                CalendarScreen(
                    events = events,
                    darkMode = darkMode,
                    onDarkModeChange = {
                        darkMode = it
                        prefs.edit().putBoolean("dark_mode", it).apply()
                    },
                    onAdd = { event -> saveEvents(events + event) },
                    onDelete = { id -> saveEvents(events.filterNot { it.id == id }) }
                )
            }
        }
    }
}

private fun loadEvents(raw: String): List<CalendarEvent> = try {
    val array = JSONArray(raw)
    (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        CalendarEvent(
            id = item.optLong("id"),
            date = item.optString("date"),
            title = item.optString("title"),
            time = item.optString("time"),
            note = item.optString("note")
        )
    }
} catch (_: Exception) { emptyList() }

private fun eventsToJson(events: List<CalendarEvent>): String {
    val array = JSONArray()
    events.forEach {
        array.put(JSONObject().apply {
            put("id", it.id); put("date", it.date); put("title", it.title)
            put("time", it.time); put("note", it.note)
        })
    }
    return array.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarScreen(
    events: List<CalendarEvent>,
    darkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit,
    onAdd: (CalendarEvent) -> Unit,
    onDelete: (Long) -> Unit
) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var showAddDialog by remember { mutableStateOf(false) }
    val dateKey = selectedDate.toString()
    val dayEvents = events.filter { it.date == dateKey }.sortedBy { it.time }
    val monthTitle = month.format(DateTimeFormatter.ofPattern("yyyy年M月", Locale.CHINA))
    val firstDayOffset = month.atDay(1).dayOfWeek.value - 1
    val daysInMonth = month.lengthOfMonth()
    val cells = (0 until 42).map { index ->
        val day = index - firstDayOffset + 1
        if (day in 1..daysInMonth) day else null
    }
    val today = LocalDate.now()
    val daysFromToday = ChronoUnit.DAYS.between(today, selectedDate)
    val countdownText = when {
        daysFromToday == 0L -> "就是今天"
        daysFromToday > 0L -> "距离还有 ${daysFromToday} 天"
        else -> "已过去 ${-daysFromToday} 天"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("简日历", fontWeight = FontWeight.Bold)
                        Text("Simple Calendar", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("深色", style = MaterialTheme.typography.labelMedium)
                        Switch(checked = darkMode, onCheckedChange = onDarkModeChange)
                    }
                    IconButton(onClick = { month = YearMonth.from(today); selectedDate = today }) {
                        Icon(Icons.Default.Today, contentDescription = "回到今天")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "添加日程")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { month = month.minusMonths(1) }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "上个月")
                }
                Text(monthTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = { month = month.plusMonths(1) }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "下个月")
                }
            }
            Row(Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(7),
                modifier = Modifier.fillMaxWidth().height(276.dp),
                userScrollEnabled = false
            ) {
                items(cells) { day ->
                    if (day == null) {
                        Box(Modifier.height(44.dp))
                    } else {
                        val date = month.atDay(day)
                        val isSelected = date == selectedDate
                        val isToday = date == today
                        val hasEvents = events.any { it.date == date.toString() }
                        Column(
                            modifier = Modifier.padding(2.dp).height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surface)
                                .clickable { selectedDate = date },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                day.toString(),
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                            if (hasEvents) {
                                Box(Modifier.padding(top = 2.dp).size(4.dp).background(
                                    if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.primary, CircleShape
                                ))
                            } else {
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Event, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    selectedDate.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Text("${dayEvents.size} 项", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                countdownText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            if (dayEvents.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Event, contentDescription = null,
                            modifier = Modifier.size(42.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                        Spacer(Modifier.height(8.dp))
                        Text("今天还没有日程", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("点击右下角 + 添加安排", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)) {
                    items(dayEvents.size) { index ->
                        val event = dayEvents[index]
                        Card(colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )) {
                            Row(Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(event.title, fontWeight = FontWeight.SemiBold)
                                    if (event.time.isNotBlank()) Text(event.time,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary)
                                    if (event.note.isNotBlank()) Text(event.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onDelete(event.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "删除日程",
                                        tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var time by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("添加日程") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(selectedDate.format(DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)),
                        color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(value = title, onValueChange = { title = it },
                        label = { Text("日程名称") }, singleLine = true)
                    OutlinedTextField(value = time, onValueChange = { time = it },
                        label = { Text("时间（例如 14:30，可不填）") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it },
                        label = { Text("备注（可不填）") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank(), onClick = {
                    onAdd(CalendarEvent(System.currentTimeMillis(), dateKey, title.trim(), time.trim(), note.trim()))
                    showAddDialog = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("取消") } }
        )
    }
}
