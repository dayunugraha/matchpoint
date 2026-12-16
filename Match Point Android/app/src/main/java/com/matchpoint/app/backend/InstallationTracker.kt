package com.matchpoint.app.backend

import android.content.Context
import android.util.Log
import com.matchpoint.app.BuildConfig
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

/**
 * Owns this installation's local-only identity — a random UUID generated once and cached in
 * SharedPreferences, deliberately independent of any hardware identifier (ANDROID_ID, serial,
 * IMEI, MAC) so a reinstall always gets a fresh one — plus writing/refreshing its row in
 * Supabase's `installations` table. Never touches match/session/player data.
 */
class InstallationTracker(context: Context, private val backend: SupabaseBackend) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val installationId: String = prefs.getString(KEY_INSTALLATION_ID, null)
        ?: UUID.randomUUID().toString().also { prefs.edit().putString(KEY_INSTALLATION_ID, it).apply() }

    /** Upsert (not insert) so a retry after a partial-registration failure never trips a
     * duplicate-key error on a row a previous attempt already wrote. */
    suspend fun recordInstallation(userId: String): Boolean {
        return try {
            backend.client.postgrest.from("installations").upsert(
                InstallationUpsert(
                    id = installationId,
                    userId = userId,
                    appVersion = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE
                )
            )
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to record installation", e)
            false
        }
    }

    /** Refreshes last_seen_at + current app version on this installation's existing row.
     * Called once per app start (see MainActivity), never per-screen. */
    suspend fun touchInstallation() {
        try {
            backend.client.postgrest.from("installations").update(
                InstallationTouch(
                    lastSeenAt = Instant.now().toString(),
                    appVersion = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE
                )
            ) {
                filter { eq("id", installationId) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update installation last_seen_at", e)
        }
    }

    /**
     * One row per installation per day (the primary key rejects repeats), which is what DAU /
     * retention queries count. Best-effort: a failure (offline, table not created yet) is only logged.
     */
    suspend fun recordDailyActivity(userId: String) {
        try {
            // A plain insert: an upsert would also need read access to the table, which the app
            // deliberately doesn't have. A second open on the same day just hits the primary key.
            backend.client.postgrest.from("daily_activity").insert(
                DailyActivityRow(
                    installationId = installationId,
                    day = java.time.LocalDate.now().toString(),
                    userId = userId,
                    appVersion = BuildConfig.VERSION_NAME
                )
            )
        } catch (e: Exception) {
            // First line only: the full exception text includes the request's auth header.
            val reason = e.message?.lineSequence()?.firstOrNull().orEmpty()
            if (!reason.contains("duplicate key")) Log.w(TAG, "Failed to record daily activity: $reason")
        }
    }

    companion object {
        private const val TAG = "InstallationTracker"
        private const val PREFS_NAME = "installation_tracker"
        private const val KEY_INSTALLATION_ID = "installation_id"
    }
}

@Serializable
private data class InstallationUpsert(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("app_version") val appVersion: String,
    @SerialName("version_code") val versionCode: Int
)

@Serializable
private data class InstallationTouch(
    @SerialName("last_seen_at") val lastSeenAt: String,
    @SerialName("app_version") val appVersion: String,
    @SerialName("version_code") val versionCode: Int
)

@Serializable
private data class DailyActivityRow(
    @SerialName("installation_id") val installationId: String,
    val day: String,
    @SerialName("user_id") val userId: String,
    @SerialName("app_version") val appVersion: String
)
