package com.boatmonitor.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.boatmonitor.MainViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val NavyDeep  = Color(0xFF0A1628)
private val NavyMid   = Color(0xFF112240)
private val NavyLight = Color(0xFF1B3A6B)
private val Cyan      = Color(0xFF00D4FF)
private val Amber     = Color(0xFFFFB347)
private val TextPrime = Color(0xFFE8F4FD)
private val TextDim   = Color(0xFF7AADCF)

@Composable
fun LogViewerScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val logs    = remember { mutableStateListOf<File>() }
    var selectedLog by remember { mutableStateOf<File?>(null) }
    var logLines    by remember { mutableStateOf<List<String>>(emptyList()) }

    // Load log list on entry
    LaunchedEffect(Unit) {
        logs.clear()
        logs.addAll(vm.logger.listLogs())
    }

    Surface(color = NavyDeep, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── Top bar ───────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NavyMid)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = Cyan)
                }
                Text(
                    "LOG FILES",
                    color = Cyan, fontWeight = FontWeight.Black, fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                if (selectedLog != null) {
                    IconButton(onClick = {
                        selectedLog?.let { file ->
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.provider",
                                file
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Log"))
                        }
                    }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share", tint = Amber)
                    }
                }
            }

            if (selectedLog == null) {
                // ── File list ─────────────────────────────────────────────────
                if (logs.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No logs yet.\nStart logging from the main screen.",
                            color = TextDim, fontSize = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(logs) { file ->
                            LogFileRow(file) {
                                selectedLog = file
                                logLines = file.readLines()
                            }
                        }
                    }
                }
            } else {
                // ── CSV preview ───────────────────────────────────────────────
                Column(modifier = Modifier.fillMaxSize()) {
                    // File header info
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(NavyLight)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(selectedLog!!.name, color = TextPrime,
                                fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${logLines.size - 1} records  •  ${selectedLog!!.length() / 1024} KB",
                                color = TextDim, fontSize = 11.sp)
                        }
                        TextButton(onClick = { selectedLog = null; logLines = emptyList() }) {
                            Text("← LIST", color = Cyan, fontSize = 12.sp)
                        }
                    }

                    // CSV rows
                    LazyColumn(
                        contentPadding = PaddingValues(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(logLines.take(500)) { line ->
                            val cols = line.split(",")
                            val isHeader = line.startsWith("timestamp")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isHeader) NavyLight else NavyMid,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if (isHeader) {
                                    cols.forEach { col ->
                                        Text(col, color = Cyan, fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f),
                                            fontFamily = FontFamily.Monospace)
                                    }
                                } else {
                                    // Format timestamp nicely
                                    val ts = cols.getOrNull(0)?.toLongOrNull()
                                    val timeStr = ts?.let {
                                        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(it))
                                    } ?: cols.getOrElse(0) { "" }

                                    Text(timeStr, color = TextDim, fontSize = 9.sp,
                                        modifier = Modifier.weight(1.4f),
                                        fontFamily = FontFamily.Monospace)
                                    cols.drop(1).forEachIndexed { i, col ->
                                        val color = when (i) {
                                            0 -> Cyan         // voltage
                                            1 -> Color(0xFFFF7A7A) // current
                                            2 -> Color(0xFF90EE90) // speed
                                            3 -> TextPrime    // course
                                            4 -> Amber        // power
                                            else -> TextDim
                                        }
                                        Text(col, color = color, fontSize = 9.sp,
                                            modifier = Modifier.weight(1f),
                                            fontFamily = FontFamily.Monospace)
                                    }
                                }
                            }
                        }
                        if (logLines.size > 501) {
                            item {
                                Text("… ${logLines.size - 501} more rows (share file to view all)",
                                    color = TextDim, fontSize = 11.sp,
                                    modifier = Modifier.padding(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LogFileRow(file: File, onClick: () -> Unit) {
    val sdf = SimpleDateFormat("yyyy-MM-dd  HH:mm:ss", Locale.US)
    val date = sdf.format(Date(file.lastModified()))
    val lines = remember(file) {
        try { file.readLines().size - 1 } catch (_: Exception) { 0 }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NavyMid, RoundedCornerShape(12.dp))
            .border(1.dp, NavyLight, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("📄", fontSize = 24.sp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(file.name, color = TextPrime, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(date, color = TextDim, fontSize = 11.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("$lines rows", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("${file.length() / 1024} KB", color = TextDim, fontSize = 11.sp)
        }
    }
}
