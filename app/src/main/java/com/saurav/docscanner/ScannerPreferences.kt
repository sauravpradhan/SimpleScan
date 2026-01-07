package com.saurav.docscanner

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("scanner_settings")

enum class OutputFormat {
    PDF, JPEG
}

enum class LaunchMode {
    SHOW_SCREEN, DIRECT_SCAN
}

object ScannerPreferences {

    private val OUTPUT_FORMAT =
        stringPreferencesKey("output_format")

    private val LAUNCH_MODE =
        stringPreferencesKey("launch_mode")

    fun outputFormat(context: Context): Flow<OutputFormat> =
        context.dataStore.data.map { prefs ->
            OutputFormat.valueOf(
                prefs[OUTPUT_FORMAT] ?: OutputFormat.PDF.name
            )
        }

    fun launchMode(context: Context): Flow<LaunchMode> =
        context.dataStore.data.map { prefs ->
            LaunchMode.valueOf(
                prefs[LAUNCH_MODE] ?: LaunchMode.SHOW_SCREEN.name
            )
        }

    suspend fun saveOutputFormat(
        context: Context,
        format: OutputFormat
    ) {
        context.dataStore.edit {
            it[OUTPUT_FORMAT] = format.name
        }
    }

    suspend fun saveLaunchMode(
        context: Context,
        mode: LaunchMode
    ) {
        context.dataStore.edit {
            it[LAUNCH_MODE] = mode.name
        }
    }
}
