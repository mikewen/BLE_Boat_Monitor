package com.boatmonitor.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "DataLogger"

class DataLogger(private val context: Context) {

    private var writer: FileWriter? = null
    private var currentFile: File? = null

    val isLogging: Boolean get() = writer != null

    fun startLog(): String {
        stopLog()
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val dir = File(context.getExternalFilesDir(null), "BoatLogs").also { it.mkdirs() }
        val file = File(dir, "boat_log_$ts.csv")
        writer = FileWriter(file, true).also {
            it.appendLine(LogEntry.CSV_HEADER)
            it.flush()
        }
        currentFile = file
        Log.i(TAG, "Logging to ${file.absolutePath}")
        return file.absolutePath
    }

    fun append(data: SensorData) {
        try {
            writer?.appendLine(LogEntry.from(data).toCsv())
            writer?.flush()
        } catch (e: Exception) {
            Log.e(TAG, "Write error", e)
        }
    }

    fun stopLog() {
        try { writer?.close() } catch (_: Exception) {}
        writer = null
    }

    fun listLogs(): List<File> {
        val dir = File(context.getExternalFilesDir(null), "BoatLogs")
        return dir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    fun currentLogPath(): String? = currentFile?.absolutePath
}
