package com.simplecalendar.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.icu.util.ChineseCalendar
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarEvent(
    val id: Long, val date: String, val title: String,
    val time: String = "", val note: String = "", val reminder: Int = 0
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 22)
        val prefs = getSharedPreferences("simple_calendar", MODE_PRIVATE)
        setContent {
            var dark by remember { mutableStateOf(prefs.getBoolean("dark_mode", false)) }
            var events by remember { mutableStateOf(loadEvents(prefs.getString("events", "[]") ?: "[]")) }
            fun save(list: List<CalendarEvent>) {
                events = list
                prefs.edit().putString("events", eventsToJson(list)).apply()
                list.forEach { scheduleReminder(this, it) }
                updateCalendarWidget(this, list)
            }
            val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) runCatching { contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(eventsToJson(events)) } }
            }
            val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) runCatching {
                    val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "[]"
                    save(loadEvents(raw))
                }
            }
            MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Color(0xFFA8BFFF), surface = Color(0xFF171C25), background = Color(0xFF10141B)) else lightColorScheme(primary = Color(0xFF365DA8), background = Color(0xFFF5F6FA), surface = Color.White)) {
                CalendarScreen(
                    events = events, dark = dark,
                    onDark = { dark = it; prefs.edit().putBoolean("dark_mode", it).apply() },
                    onSave = { item -> save(events.filterNot { it.id == item.id } + item) },
                    onDelete = { id -> save(events.filterNot { it.id == id }) },
                    onExport = { exportLauncher.launch("simplecalendar-backup.json") },
                    onImport = { importLauncher.launch(arrayOf("application/json", "text/*")) }
                )
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("calendar_reminders", "日程提醒", NotificationManager.IMPORTANCE_DEFAULT)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "日程提醒"
        val note = intent.getStringExtra("note") ?: ""
        val notification = NotificationCompat.Builder(context, "calendar_reminders")
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title).setContentText(note.ifBlank { "你的日程即将开始" })
            .setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
        runCatching { NotificationManagerCompat.from(context).notify(intent.getLongExtra("event_id", 0L).toInt(), notification) }
    }
}

private fun scheduleReminder(context: Context, event: CalendarEvent) {
    if (event.reminder <= 0 || event.time.isBlank()) return
    val dateTime = runCatching { LocalDateTime.of(LocalDate.parse(event.date), LocalTime.parse(event.time)) }.getOrNull() ?: return
    val trigger = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - event.reminder * 60_000L
    if (trigger <= System.currentTimeMillis()) return
    val intent = Intent(context, ReminderReceiver::class.java).apply {
        putExtra("title", event.title); putExtra("note", event.note); putExtra("event_id", event.id)
    }
    val pending = PendingIntent.getBroadcast(context, event.id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    runCatching { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending) }
}

private fun updateCalendarWidget(context: Context, events: List<CalendarEvent>) {
    val manager = android.appwidget.AppWidgetManager.getInstance(context)
    val ids = manager.getAppWidgetIds(android.content.ComponentName(context, CalendarWidgetProvider::class.java))
    ids.forEach { CalendarWidgetProvider.update(context, manager, it, events) }
}

private fun loadEvents(raw: String): List<CalendarEvent> = try {
    val a = JSONArray(raw)
    (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        CalendarEvent(o.optLong("id"), o.optString("date"), o.optString("title"), o.optString("time"), o.optString("note"), o.optInt("reminder"))
    }
} catch (_: Exception) { emptyList() }

private fun eventsToJson(events: List<CalendarEvent>): String {
    val a = JSONArray()
    events.forEach { e -> a.put(JSONObject().put("id", e.id).put("date", e.date).put("title", e.title).put("time", e.time).put("note", e.note).put("reminder", e.reminder)) }
    return a.toString(2)
}

private fun lunarLabel(date: LocalDate): String = runCatching {
    val c = ChineseCalendar()
    c.timeInMillis = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val months = listOf("正月","二月","三月","四月","五月","六月","七月","八月","九月","十月","冬月","腊月")
    val days = listOf("初一","初二","初三","初四","初五","初六","初七","初八","初九","初十","十一","十二","十三","十四","十五","十六","十七","十八","十九","二十","廿一","廿二","廿三","廿四","廿五","廿六","廿七","廿八","廿九","三十")
    val m = c.get(ChineseCalendar.MONTH).coerceIn(0, 11)
    val d = c.get(ChineseCalendar.DAY_OF_MONTH).coerceIn(1, 30)
    (if (c.get(ChineseCalendar.IS_LEAP_MONTH) == 1) "闰" else "") + months[m] + days[d - 1]
}.getOrDefault("农历")

private fun holiday(date: LocalDate): String {
    val fixed = mapOf("01-01" to "元旦", "05-01" to "劳动节", "10-01" to "国庆节", "12-25" to "圣诞节")
    return fixed[date.format(DateTimeFormatter.ofPattern("MM-dd"))] ?: when (date) {
        else -> ""
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarScreen(
    events: List<CalendarEvent>, dark: Boolean, onDark: (Boolean) -> Unit,
    onSave: (CalendarEvent) -> Unit, onDelete: (Long) -> Unit,
    onExport: () -> Unit, onImport: () -> Unit
) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selected by remember { mutableStateOf(LocalDate.now()) }
    var weekMode by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<CalendarEvent?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val filtered = events.filter { search.isBlank() || it.title.contains(search, true) || it.note.contains(search, true) }.sortedWith(compareBy<CalendarEvent> { it.date }.thenBy { it.time })
    val dayEvents = filtered.filter { it.date == selected.toString() }
    val offset = month.atDay(1).dayOfWeek.value - 1
    val days = (0 until 42).map { i -> i - offset + 1 }.filter { it in 1..month.lengthOfMonth() }
    val weekStart = selected.minusDays((selected.dayOfWeek.value - 1).toLong())
    val weekDates = (0..6).map { weekStart.plusDays(it.toLong()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("简日历", fontWeight = FontWeight.Bold); Text("SIMPLE CALENDAR", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                actions = {
                    TextButton(onClick = { weekMode = !weekMode }) { Text(if (weekMode) "月视图" else "周视图") }
                    IconButton(onClick = { selected = today; month = YearMonth.from(today) }) { Icon(Icons.Default.Today, "今天") }
                    IconButton(onClick = onExport) { Icon(Icons.Default.FileUpload, "导出备份") }
                    IconButton(onClick = onImport) { Icon(Icons.Default.FileDownload, "导入备份") }
                }
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { editing = null; showEditor = true }) { Icon(Icons.Default.Add, "添加日程") } }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(month.format(DateTimeFormatter.ofPattern("yyyy年M月", Locale.CHINA)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("深色", style = MaterialTheme.typography.labelSmall)
                Switch(checked = dark, onCheckedChange = onDark)
            }
            OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("搜索日程和备注") }, leadingIcon = { Icon(Icons.Default.Search, null) })
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (weekMode) selected = selected.minusWeeks(1) else month = month.minusMonths(1) }) { Icon(Icons.Default.ChevronLeft, "上一页") }
                Text(if (weekMode) "${weekStart.monthValue}月${weekStart.dayOfMonth}日 - ${weekDates.last().monthValue}月${weekDates.last().dayOfMonth}日" else month.format(DateTimeFormatter.ofPattern("yyyy年M月", Locale.CHINA)), fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { if (weekMode) selected = selected.plusWeeks(1) else month = month.plusMonths(1) }) { Icon(Icons.Default.ChevronRight, "下一页") }
            }
            Row(Modifier.fillMaxWidth()) { listOf("一","二","三","四","五","六","日").forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
            Spacer(Modifier.height(6.dp))
            if (weekMode) {
                Row(Modifier.fillMaxWidth()) {
                    weekDates.forEach { date -> DateCell(date, date == selected, date == today, events.any { it.date == date.toString() }, lunarLabel(date), Modifier.weight(1f)) { selected = date; month = YearMonth.from(date) } }
                }
            } else {
                LazyVerticalGrid(columns = GridCells.Fixed(7), modifier = Modifier.fillMaxWidth().height(250.dp), userScrollEnabled = false) {
                    gridItems((0 until 42).map { i -> i - offset + 1 }) { day ->
                        if (day !in 1..month.lengthOfMonth()) Box(Modifier.height(40.dp)) else {
                            val date = month.atDay(day)
                            DateCell(date, date == selected, date == today, events.any { it.date == date.toString() }, lunarLabel(date), Modifier.fillMaxWidth()) { selected = date }
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            val gap = ChronoUnit.DAYS.between(today, selected)
            val countdown = when { gap == 0L -> "今天"; gap > 0 -> "距离还有 $gap 天"; else -> "已过去 ${-gap} 天" }
            Text(selected.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(countdown, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                Text(lunarLabel(selected) + if (holiday(selected).isNotBlank()) " · ${holiday(selected)}" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text("${dayEvents.size} 项", style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(8.dp))
            if (search.isNotBlank()) {
                Text("搜索结果 · ${filtered.size} 项", style = MaterialTheme.typography.labelMedium)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.id }) { EventCard(it, { editing = it; showEditor = true }, { onDelete(it.id) }) }
                }
            } else if (dayEvents.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { Text("暂无日程 · 点击 + 添加安排", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(dayEvents, key = { it.id }) { EventCard(it, { editing = it; showEditor = true }, { onDelete(it.id) }) }
                }
            }
        }
    }
    if (showEditor) {
        EventEditor(editing, selected, onDismiss = { showEditor = false }, onSave = { onSave(it); showEditor = false })
    }
}

@Composable
private fun DateCell(date: LocalDate, selected: Boolean, today: Boolean, hasEvents: Boolean, lunar: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.padding(1.dp).height(52.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(date.dayOfMonth.toString(), fontWeight = if (today || selected) FontWeight.Bold else FontWeight.Normal, color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
        Text(lunar.takeLast(2), style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = .8f) else MaterialTheme.colorScheme.onSurfaceVariant)
        if (hasEvents) Box(Modifier.size(4.dp).clip(CircleShape).background(if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary))
    }
}

@Composable
private fun EventCard(event: CalendarEvent, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), onClick = onEdit) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(event.title, fontWeight = FontWeight.SemiBold)
                Text(listOf(event.date, event.time).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                if (event.note.isNotBlank()) Text(event.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (event.reminder > 0) Text("提醒：提前${event.reminder}分钟", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "删除", tint = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun EventEditor(old: CalendarEvent?, selected: LocalDate, onDismiss: () -> Unit, onSave: (CalendarEvent) -> Unit) {
    var title by remember { mutableStateOf(old?.title ?: "") }
    var date by remember { mutableStateOf(old?.date ?: selected.toString()) }
    var time by remember { mutableStateOf(old?.time ?: "09:00") }
    var note by remember { mutableStateOf(old?.note ?: "") }
    var reminder by remember { mutableIntStateOf(old?.reminder ?: 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (old == null) "新建日程" else "编辑日程") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("名称") }, singleLine = true)
                OutlinedTextField(date, { date = it }, label = { Text("日期 YYYY-MM-DD") }, singleLine = true)
                OutlinedTextField(time, { time = it }, label = { Text("时间 HH:MM") }, singleLine = true)
                OutlinedTextField(note, { note = it }, label = { Text("备注") }, minLines = 2)
                Text("提醒时间", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(0, 5, 10, 30, 60).forEach { m ->
                        FilterChip(selected = reminder == m, onClick = { reminder = m }, label = { Text(if (m == 0) "关闭" else "${m}分前") })
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank() && runCatching { LocalDate.parse(date); LocalTime.parse(time); true }.getOrDefault(false), onClick = { onSave(CalendarEvent(old?.id ?: System.currentTimeMillis(), date, title.trim(), time, note.trim(), reminder)) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
