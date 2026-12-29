package org.commitmentblocker.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.commitmentblocker.focus.HabitGrowthMath
import org.commitmentblocker.focus.TimetableAlarmScheduler
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.BackupDataChangeTracker
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseDao
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.persistence.HabitLogEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.persistence.LoanEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.commitmentblocker.persistence.TimetableEntryEntity
import org.commitmentblocker.persistence.TodoTaskEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

data class BackupResult(
    val succeeded: Boolean,
    val message: String,
    val providerName: String = "",
    val fileName: String = "",
    val payloadHash: String = "",
    val skippedUnchanged: Boolean = false
)

data class DriveTargetInfo(
    val providerName: String,
    val fileName: String
)

/**
 * Resolves a human-readable cloud/storage provider name (e.g., "Google Drive",
 * "OneDrive", "Nextcloud", "Proton Drive", "Dropbox", "Device Storage") and
 * display file name from an Android Storage Access Framework (SAF) [Uri].
 */
object DriveProviderResolver {

    fun resolveProviderNameFromAuthority(authority: String?): String? {
        val raw = authority?.trim()?.lowercase() ?: return null
        if (raw.isEmpty()) return null
        return when {
            raw.contains("com.google.android.apps.docs") -> "Google Drive"
            raw.contains("com.microsoft.skydrive") || raw.contains("onedrive") -> "OneDrive"
            raw.contains("com.dropbox") -> "Dropbox"
            raw.contains("proton") && raw.contains("drive") -> "Proton Drive"
            raw.contains("nextcloud") -> "Nextcloud"
            raw.contains("owncloud") -> "ownCloud"
            raw.contains("com.box.android") -> "Box"
            raw.contains("pcloud") -> "pCloud"
            raw.contains("mega.privacy") -> "MEGA"
            raw.contains("sec.android.app.myfiles") || raw.contains("samsung") -> "Samsung Drive"
            raw == "com.android.externalstorage.documents" -> "Device Storage"
            raw == "com.android.providers.downloads.documents" -> "Downloads"
            else -> null
        }
    }

    fun resolve(context: Context, uri: Uri): DriveTargetInfo {
        val authority = uri.authority
        val knownName = resolveProviderNameFromAuthority(authority)
        val resolvedName = knownName ?: run {
            if (!authority.isNullOrBlank()) {
                try {
                    val pm = context.packageManager
                    val providerInfo = pm.resolveContentProvider(authority, 0)
                    val label = providerInfo?.loadLabel(pm)?.toString()?.trim()
                    if (!label.isNullOrBlank()) label
                    else providerInfo?.applicationInfo?.loadLabel(pm)?.toString()?.trim()
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
        }?.takeIf { it.isNotBlank() } ?: "Drive"

        val fileName = try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.trim() else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }?.takeIf { it.isNotBlank() } ?: "Nerd-Sync.nerdbackup"

        return DriveTargetInfo(providerName = resolvedName, fileName = fileName)
    }
}

/**
 * Pure AES-256-GCM + PBKDF2WithHmacSHA256 encryption helper for `.nerdbackup` files.
 */
object BackupCrypto {
    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    fun encrypt(plaintext: String, passphrase: String): String {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters." }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val envelope = JSONObject().apply {
            put("format", "nerdbackup-v1")
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        }
        return envelope.toString()
    }

    fun decrypt(envelopeJson: String, passphrase: String): String {
        val obj = JSONObject(envelopeJson)
        require(obj.optString("format") == "nerdbackup-v1") { "Unsupported backup format." }
        val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
        val ciphertext = Base64.decode(obj.getString("data"), Base64.NO_WRAP)
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = cipher.doFinal(ciphertext)
        return String(plainBytes, Charsets.UTF_8)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}

/**
 * Exports and imports password-encrypted local `.nerdbackup` archives for
 * Expenses, Budgets, Income, Recurring Bills, To-Do Tasks, Daily Habits, and Focus Sessions.
 *
 * SECURITY INVARIANT: Active commitments are intentionally NEVER overwritten by backup restore,
 * so restoring a backup can never weaken, pause, or cancel an active commitment.
 */
@Singleton
class EncryptedBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val expenseDao: ExpenseDao,
    private val focusAndTodoDao: FocusAndTodoDao,
    private val preferences: AppPreferencesDataStore,
    private val changeTracker: BackupDataChangeTracker
) {

    private val restoreDepth = AtomicInteger(0)
    @Volatile private var suppressObserverUntilElapsedMs: Long = 0L

    /**
     * True while a backup restore is inserting rows into Room (plus a short post-commit cooldown
     * so asynchronous `InvalidationTracker` callbacks cannot trigger an overwrite upload).
     */
    val isRestoring: Boolean
        get() = restoreDepth.get() > 0 || SystemClock.elapsedRealtime() < suppressObserverUntilElapsedMs

    private suspend fun buildCanonicalSnapshot(): Pair<JSONObject, String> {
        val data = JSONObject().apply {
            put("expenses", JSONArray().apply {
                expenseDao.getAllExpensesSnapshot().forEach { e ->
                    put(JSONObject().apply {
                        put("title", e.title)
                        put("amountMinorUnits", e.amountMinorUnits)
                        put("currencyCode", e.currencyCode)
                        put("category", e.category)
                        put("note", e.note)
                        put("timestampEpochMs", e.timestampEpochMs)
                        put("localDateIso", e.localDateIso)
                    })
                }
            })
            put("budgets", JSONArray().apply {
                expenseDao.getBudgetsSnapshot().forEach { b ->
                    put(JSONObject().apply {
                        put("currencyCode", b.currencyCode)
                        put("category", b.category)
                        put("monthlyLimitMinorUnits", b.monthlyLimitMinorUnits)
                    })
                }
            })
            put("income", JSONArray().apply {
                expenseDao.getIncomeSnapshot().forEach { i ->
                    put(JSONObject().apply {
                        put("title", i.title)
                        put("amountMinorUnits", i.amountMinorUnits)
                        put("currencyCode", i.currencyCode)
                        put("timestampEpochMs", i.timestampEpochMs)
                        put("localDateIso", i.localDateIso)
                    })
                }
            })
            put("recurring", JSONArray().apply {
                expenseDao.getRecurringExpensesSnapshot().forEach { r ->
                    put(JSONObject().apply {
                        put("title", r.title)
                        put("amountMinorUnits", r.amountMinorUnits)
                        put("currencyCode", r.currencyCode)
                        put("category", r.category)
                        put("dayOfMonth", r.dayOfMonth)
                        put("lastLoggedMonthIso", r.lastLoggedMonthIso)
                        put("billingCycleDays", r.billingCycleDays)
                        put("startDateIso", r.startDateIso)
                        put("nextRenewalDateIso", r.nextRenewalDateIso)
                        put("notify7DaysBefore", r.notify7DaysBefore)
                        put("notify3DaysBefore", r.notify3DaysBefore)
                        put("lastNotified7dRenewalIso", r.lastNotified7dRenewalIso)
                        put("lastNotified3dRenewalIso", r.lastNotified3dRenewalIso)
                    })
                }
            })
            put("tasks", JSONArray().apply {
                focusAndTodoDao.getAllTasksSnapshot().forEach { t ->
                    put(JSONObject().apply {
                        put("title", t.title)
                        put("category", t.category)
                        put("estimatedMinutes", t.estimatedMinutes)
                        put("isCompleted", t.isCompleted)
                        put("createdAtEpochMs", t.createdAtEpochMs)
                        if (t.completedAtEpochMs != null) {
                            put("completedAtEpochMs", t.completedAtEpochMs)
                        }
                    })
                }
            })
            put("habits", JSONArray().apply {
                focusAndTodoDao.getHabitsSnapshot().forEach { h ->
                    put(JSONObject().apply {
                        put("title", h.title)
                        put("createdAtEpochMs", h.createdAtEpochMs)
                        put("lastCompletedDateIso", h.lastCompletedDateIso)
                        put("currentStreak", h.currentStreak)
                        put("habitType", h.habitType)
                        put("targetValue", h.targetValue)
                        put("unitLabel", h.unitLabel)
                        put("scheduledDaysMask", h.scheduledDaysMask)
                        put("reminderHour", h.reminderHour)
                        put("reminderMinute", h.reminderMinute)
                        put("bestStreak", h.bestStreak)
                    })
                }
            })
            val habitsById = focusAndTodoDao.getHabitsSnapshot().associateBy { it.id }
            put("habitLogs", JSONArray().apply {
                focusAndTodoDao.getHabitLogsSnapshot().forEach { log ->
                    val habitTitle = habitsById[log.habitId]?.title ?: return@forEach
                    put(JSONObject().apply {
                        put("habitTitle", habitTitle)
                        put("localDateIso", log.localDateIso)
                        put("completedValue", log.completedValue)
                        put("completedAtEpochMs", log.completedAtEpochMs)
                    })
                }
            })
            put("timetableEntries", JSONArray().apply {
                focusAndTodoDao.getTimetableEntriesSnapshot().forEach { t ->
                    put(JSONObject().apply {
                        put("title", t.title)
                        put("location", t.location)
                        put("daysMask", t.daysMask)
                        put("startHour", t.startHour)
                        put("startMinute", t.startMinute)
                        put("endHour", t.endHour)
                        put("endMinute", t.endMinute)
                        put("notify60MinBefore", t.notify60MinBefore)
                        put("notify30MinBefore", t.notify30MinBefore)
                        put("ringAsAlarm", t.ringAsAlarm)
                        put("createdAtEpochMs", t.createdAtEpochMs)
                    })
                }
            })
            put("focusSessions", JSONArray().apply {
                focusAndTodoDao.getFocusSessionsSnapshot().forEach { f ->
                    put(JSONObject().apply {
                        put("taskTitle", f.taskTitle)
                        put("category", f.category)
                        put("plannedMinutes", f.plannedMinutes)
                        put("completedMillis", f.completedMillis)
                        put("dndEnabled", f.dndEnabled)
                        put("completedFully", f.completedFully)
                        put("startedAtEpochMs", f.startedAtEpochMs)
                        put("endedAtEpochMs", f.endedAtEpochMs)
                        put("localDateIso", f.localDateIso)
                        put("completionNote", f.completionNote)
                        put("focusQuality", f.focusQuality)
                        put("distractionAttempts", f.distractionAttempts)
                    })
                }
            })
            put("loans", JSONArray().apply {
                expenseDao.getLoansSnapshot().forEach { l ->
                    put(JSONObject().apply {
                        put("borrowerName", l.borrowerName)
                        put("principalMinorUnits", l.principalMinorUnits)
                        put("repaidMinorUnits", l.repaidMinorUnits)
                        put("currencyCode", l.currencyCode)
                        put("note", l.note)
                        put("lentDateIso", l.lentDateIso)
                        put("dueDateIso", l.dueDateIso)
                        put("status", l.status)
                        put("settledDateIso", l.settledDateIso)
                        put("createdAtEpochMs", l.createdAtEpochMs)
                    })
                }
            })
            put("preferences", JSONObject().apply {
                val widgetCfg = preferences.getWidgetFocusConfig()
                put("userDisplayName", preferences.userDisplayName.first())
                put("defaultCurrencyCode", preferences.defaultCurrencyCode.first())
                put("grayscaleDuringFocus", preferences.grayscaleDuringFocus.first())
                put("focusSuspendTrackedApps", preferences.focusSuspendTrackedApps.first())
                put("mindfulFrictionEnabled", preferences.mindfulFrictionEnabled.first())
                put("suppressBlockedNotifications", preferences.suppressBlockedNotifications.first())
                put("biometricLockEnabled", preferences.biometricLockEnabled.first())
                put("breathArrivalEnabled", preferences.breathArrivalEnabled.first())
                put("widgetFocusMode", widgetCfg.mode)
                put("widgetTimerMinutes", widgetCfg.timerMinutes)
                put("widgetPomodoroMinutes", widgetCfg.pomodoroMinutes)
                put("widgetShortBreakMinutes", widgetCfg.shortBreakMinutes)
                put("widgetLongBreakMinutes", widgetCfg.longBreakMinutes)
            })
        }
        val contentHash = BackupCrypto.sha256Hex(data.toString())
        data.put("exportedDate", LocalDate.now().toString())
        return data to contentHash
    }

    private suspend fun buildEncryptedPayload(passphrase: String): Pair<String, String> {
        val (payload, hash) = buildCanonicalSnapshot()
        return BackupCrypto.encrypt(payload.toString(), passphrase) to hash
    }

    suspend fun exportEncryptedBackup(passphrase: String): BackupResult = withContext(Dispatchers.IO) {
        try {
            val (encrypted, hash) = buildEncryptedPayload(passphrase)
            val fileName = "Nerd-Backup-${LocalDate.now()}.nerdbackup"
            val path = saveBackupToDownloads(encrypted, fileName)
            BackupResult(true, "Backup saved to $path", payloadHash = hash)
        } catch (e: Exception) {
            BackupResult(false, "Backup failed: ${e.message}")
        }
    }

    fun resolveDriveTarget(uri: Uri): DriveTargetInfo = DriveProviderResolver.resolve(context, uri)

    /**
     * Checks whether [passphrase] matches an already-encrypted backup stored at [uri].
     * Returns `true` if the file is empty/brand-new (first sync) or decrypts cleanly,
     * and `false` if an existing encrypted backup is present and decryption fails.
     */
    suspend fun verifyDrivePassphraseIfExisting(uri: Uri, passphrase: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val existing = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                    it.readText()
                }?.trim().orEmpty()
                if (existing.isEmpty()) return@withContext true
                val obj = runCatching { JSONObject(existing) }.getOrNull() ?: return@withContext true
                if (obj.optString("format") != "nerdbackup-v1") return@withContext true
                runCatching { BackupCrypto.decrypt(existing, passphrase) }.isSuccess
            } catch (_: Exception) {
                // Provider does not allow reading before first write; allow sync to proceed
                true
            }
        }

    /**
     * Syncs an end-to-end encrypted `.nerdbackup` file to any Android Storage Access Framework
     * Document Provider (Google Drive, OneDrive, Samsung, Nextcloud, Proton Drive, Dropbox, etc.).
     * When [skipIfUnchangedHash] matches the current canonical data hash, skips encryption and I/O.
     */
    suspend fun exportEncryptedBackupToUri(
        uri: Uri,
        passphrase: String,
        skipIfUnchangedHash: String? = null
    ): BackupResult = withContext(Dispatchers.IO) {
        val target = DriveProviderResolver.resolve(context, uri)
        try {
            val (payload, contentHash) = buildCanonicalSnapshot()
            if (!skipIfUnchangedHash.isNullOrBlank() && skipIfUnchangedHash == contentHash) {
                return@withContext BackupResult(
                    succeeded = true,
                    message = "Already backed up to ${target.providerName}",
                    providerName = target.providerName,
                    fileName = target.fileName,
                    payloadHash = contentHash,
                    skippedUnchanged = true
                )
            }
            val encrypted = BackupCrypto.encrypt(payload.toString(), passphrase)
            val stream = try {
                context.contentResolver.openOutputStream(uri, "wt")
            } catch (_: Exception) {
                null
            } ?: context.contentResolver.openOutputStream(uri, "w")
            stream?.use { out ->
                out.write(encrypted.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext BackupResult(
                succeeded = false,
                message = "Could not write to ${target.providerName} file",
                providerName = target.providerName,
                fileName = target.fileName
            )
            BackupResult(
                succeeded = true,
                message = "Backed up to ${target.providerName}",
                providerName = target.providerName,
                fileName = target.fileName,
                payloadHash = contentHash
            )
        } catch (e: Exception) {
            BackupResult(
                succeeded = false,
                message = "${target.providerName} backup failed: ${e.message}",
                providerName = target.providerName,
                fileName = target.fileName
            )
        }
    }

    suspend fun importEncryptedBackup(encryptedContent: String, passphrase: String): BackupResult =
        withContext(Dispatchers.IO) {
            restoreDepth.incrementAndGet()
            try {
                val plain = BackupCrypto.decrypt(encryptedContent, passphrase)
                val obj = JSONObject(plain)
                val importedCount = changeTracker.runInTransaction {
                    var count = 0
                    val existingExpenses = expenseDao.getAllExpensesSnapshot()
                        .map { "${it.timestampEpochMs}|${it.title}|${it.amountMinorUnits}|${it.currencyCode}" }
                        .toMutableSet()
                    val existingIncome = expenseDao.getIncomeSnapshot()
                        .map { "${it.timestampEpochMs}|${it.title}|${it.amountMinorUnits}|${it.currencyCode}" }
                        .toMutableSet()
                    val existingRecurring = expenseDao.getRecurringExpensesSnapshot()
                        .map { "${it.title}|${it.amountMinorUnits}|${it.currencyCode}|${it.dayOfMonth}" }
                        .toMutableSet()
                    val existingTasksByKey = focusAndTodoDao.getAllTasksSnapshot()
                        .associateBy { "${it.createdAtEpochMs}|${it.title}" }
                        .toMutableMap()
                    val existingHabits = focusAndTodoDao.getHabitsSnapshot()
                        .map { it.title.trim().lowercase() }
                        .toMutableSet()
                    val existingFocus = focusAndTodoDao.getFocusSessionsSnapshot()
                        .map { "${it.startedAtEpochMs}|${it.endedAtEpochMs}|${it.taskTitle}" }
                        .toMutableSet()
                    val existingLoansByKey = expenseDao.getLoansSnapshot()
                        .associateBy { "${it.createdAtEpochMs}|${it.borrowerName}|${it.principalMinorUnits}|${it.currencyCode}" }
                        .toMutableMap()

                    obj.optJSONArray("expenses")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val e = arr.getJSONObject(i)
                            val entity = ExpenseEntity(
                                title = e.getString("title"),
                                amountMinorUnits = e.getLong("amountMinorUnits"),
                                currencyCode = e.getString("currencyCode"),
                                category = e.getString("category"),
                                note = e.optString("note", ""),
                                timestampEpochMs = e.getLong("timestampEpochMs"),
                                localDateIso = e.getString("localDateIso")
                            )
                            val key = "${entity.timestampEpochMs}|${entity.title}|${entity.amountMinorUnits}|${entity.currencyCode}"
                            if (existingExpenses.add(key)) {
                                expenseDao.insertExpense(entity)
                                count++
                            }
                        }
                    }
                    val existingBudgets = expenseDao.getBudgetsSnapshot()
                        .associate { "${it.currencyCode}|${it.category}" to it.monthlyLimitMinorUnits }
                    obj.optJSONArray("budgets")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val b = arr.getJSONObject(i)
                            val entity = ExpenseBudgetEntity(
                                currencyCode = b.getString("currencyCode"),
                                category = b.getString("category"),
                                monthlyLimitMinorUnits = b.getLong("monthlyLimitMinorUnits")
                            )
                            val key = "${entity.currencyCode}|${entity.category}"
                            if (existingBudgets[key] != entity.monthlyLimitMinorUnits) {
                                expenseDao.upsertBudget(entity)
                                count++
                            }
                        }
                    }
                    obj.optJSONArray("income")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val inc = arr.getJSONObject(i)
                            val entity = IncomeEntity(
                                title = inc.getString("title"),
                                amountMinorUnits = inc.getLong("amountMinorUnits"),
                                currencyCode = inc.getString("currencyCode"),
                                timestampEpochMs = inc.getLong("timestampEpochMs"),
                                localDateIso = inc.getString("localDateIso")
                            )
                            val key = "${entity.timestampEpochMs}|${entity.title}|${entity.amountMinorUnits}|${entity.currencyCode}"
                            if (existingIncome.add(key)) {
                                expenseDao.insertIncome(entity)
                                count++
                            }
                        }
                    }
                    obj.optJSONArray("recurring")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val r = arr.getJSONObject(i)
                            val entity = RecurringExpenseEntity(
                                title = r.getString("title"),
                                amountMinorUnits = r.getLong("amountMinorUnits"),
                                currencyCode = r.getString("currencyCode"),
                                category = r.getString("category"),
                                dayOfMonth = r.getInt("dayOfMonth"),
                                lastLoggedMonthIso = r.optString("lastLoggedMonthIso", ""),
                                billingCycleDays = r.optInt("billingCycleDays", 30),
                                startDateIso = r.optString("startDateIso", ""),
                                nextRenewalDateIso = r.optString("nextRenewalDateIso", ""),
                                notify7DaysBefore = r.optBoolean("notify7DaysBefore", true),
                                notify3DaysBefore = r.optBoolean("notify3DaysBefore", true),
                                lastNotified7dRenewalIso = r.optString("lastNotified7dRenewalIso", ""),
                                lastNotified3dRenewalIso = r.optString("lastNotified3dRenewalIso", "")
                            )
                            val key = "${entity.title}|${entity.amountMinorUnits}|${entity.currencyCode}|${entity.dayOfMonth}"
                            if (existingRecurring.add(key)) {
                                expenseDao.upsertRecurringExpense(entity)
                                count++
                            }
                        }
                    }
                    obj.optJSONArray("tasks")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val t = arr.getJSONObject(i)
                            val completedAt = if (t.has("completedAtEpochMs") && !t.isNull("completedAtEpochMs")) {
                                t.optLong("completedAtEpochMs")
                            } else {
                                null
                            }
                            val entity = TodoTaskEntity(
                                title = t.getString("title"),
                                category = t.optString("category", ""),
                                estimatedMinutes = t.optInt("estimatedMinutes", 25),
                                isCompleted = t.optBoolean("isCompleted", false),
                                createdAtEpochMs = t.optLong("createdAtEpochMs", System.currentTimeMillis()),
                                completedAtEpochMs = completedAt
                            )
                            val key = "${entity.createdAtEpochMs}|${entity.title}"
                            val existing = existingTasksByKey[key]
                            if (existing == null) {
                                focusAndTodoDao.insertTask(entity)
                                existingTasksByKey[key] = entity
                                count++
                            } else if (entity.isCompleted && !existing.isCompleted) {
                                val completedAtMs = entity.completedAtEpochMs ?: System.currentTimeMillis()
                                focusAndTodoDao.setTaskCompleted(existing.id, true, completedAtMs)
                                existingTasksByKey[key] = existing.copy(
                                    isCompleted = true,
                                    completedAtEpochMs = completedAtMs
                                )
                                count++
                            }
                        }
                    }
                    obj.optJSONArray("habits")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val h = arr.getJSONObject(i)
                            val entity = DailyHabitEntity(
                                title = h.getString("title"),
                                createdAtEpochMs = h.optLong("createdAtEpochMs", System.currentTimeMillis()),
                                lastCompletedDateIso = h.optString("lastCompletedDateIso", ""),
                                currentStreak = h.optInt("currentStreak", 0),
                                habitType = h.optString("habitType", DailyHabitEntity.TYPE_CHECK),
                                targetValue = h.optInt("targetValue", 1).coerceAtLeast(1),
                                unitLabel = h.optString("unitLabel", ""),
                                scheduledDaysMask = h.optInt("scheduledDaysMask", DailyHabitEntity.DAYS_EVERY_DAY),
                                reminderHour = h.optInt("reminderHour", -1),
                                reminderMinute = h.optInt("reminderMinute", -1),
                                bestStreak = h.optInt("bestStreak", h.optInt("currentStreak", 0))
                            )
                            if (existingHabits.add(entity.title.trim().lowercase())) {
                                focusAndTodoDao.upsertHabit(entity)
                                count++
                            }
                        }
                    }
                    val habitsByLowerTitle = focusAndTodoDao.getHabitsSnapshot()
                        .associateBy { it.title.trim().lowercase() }
                    val existingHabitLogsByKey = focusAndTodoDao.getHabitLogsSnapshot()
                        .associateBy { "${it.habitId}|${it.localDateIso}" }
                        .toMutableMap()
                    obj.optJSONArray("habitLogs")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val log = arr.getJSONObject(i)
                            val titleKey = log.optString("habitTitle", "").trim().lowercase()
                            val habit = habitsByLowerTitle[titleKey] ?: continue
                            val dateIso = log.optString("localDateIso", "")
                            if (dateIso.isBlank()) continue
                            val key = "${habit.id}|$dateIso"
                            val incomingVal = log.optInt("completedValue", 1).coerceAtLeast(1)
                            val existing = existingHabitLogsByKey[key]
                            if (existing == null) {
                                val entity = HabitLogEntity(
                                    habitId = habit.id,
                                    localDateIso = dateIso,
                                    completedValue = incomingVal,
                                    completedAtEpochMs = log.optLong("completedAtEpochMs", System.currentTimeMillis())
                                )
                                focusAndTodoDao.upsertHabitLog(entity)
                                existingHabitLogsByKey[key] = entity
                                count++
                            } else if (incomingVal > existing.completedValue) {
                                val merged = existing.copy(
                                    completedValue = incomingVal,
                                    completedAtEpochMs = log.optLong("completedAtEpochMs", existing.completedAtEpochMs)
                                )
                                focusAndTodoDao.upsertHabitLog(merged)
                                existingHabitLogsByKey[key] = merged
                                count++
                            }
                        }
                    }
                    val existingTimetable = focusAndTodoDao.getTimetableEntriesSnapshot()
                        .map { "${it.title.trim().lowercase()}|${it.daysMask}|${it.startHour}:${it.startMinute}" }
                        .toMutableSet()
                    obj.optJSONArray("timetableEntries")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val t = arr.getJSONObject(i)
                            val entity = TimetableEntryEntity(
                                title = t.getString("title"),
                                location = t.optString("location", ""),
                                daysMask = t.optInt("daysMask", DailyHabitEntity.DAYS_WEEKDAYS),
                                startHour = t.getInt("startHour"),
                                startMinute = t.getInt("startMinute"),
                                endHour = t.getInt("endHour"),
                                endMinute = t.getInt("endMinute"),
                                notify60MinBefore = t.optBoolean("notify60MinBefore", true),
                                notify30MinBefore = t.optBoolean("notify30MinBefore", true),
                                ringAsAlarm = t.optBoolean("ringAsAlarm", true),
                                createdAtEpochMs = t.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                            val key = "${entity.title.trim().lowercase()}|${entity.daysMask}|${entity.startHour}:${entity.startMinute}"
                            if (existingTimetable.add(key)) {
                                focusAndTodoDao.upsertTimetableEntry(entity)
                                count++
                            }
                        }
                    }
                    obj.optJSONArray("focusSessions")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val f = arr.getJSONObject(i)
                            val entity = FocusSessionEntity(
                                taskId = null,
                                taskTitle = f.getString("taskTitle"),
                                category = f.optString("category", ""),
                                plannedMinutes = f.getInt("plannedMinutes"),
                                completedMillis = f.getLong("completedMillis"),
                                dndEnabled = f.optBoolean("dndEnabled", false),
                                completedFully = f.optBoolean("completedFully", true),
                                startedAtEpochMs = f.getLong("startedAtEpochMs"),
                                endedAtEpochMs = f.getLong("endedAtEpochMs"),
                                localDateIso = f.getString("localDateIso"),
                                completionNote = f.optString("completionNote", ""),
                                focusQuality = f.optString("focusQuality", ""),
                                distractionAttempts = f.optInt("distractionAttempts", 0)
                            )
                            val key = "${entity.startedAtEpochMs}|${entity.endedAtEpochMs}|${entity.taskTitle}"
                            if (existingFocus.add(key)) {
                                focusAndTodoDao.insertFocusSession(entity)
                                count++
                            }
                        }
                    }
                    obj.optJSONArray("loans")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val l = arr.getJSONObject(i)
                            val entity = LoanEntity(
                                borrowerName = l.getString("borrowerName"),
                                principalMinorUnits = l.getLong("principalMinorUnits"),
                                repaidMinorUnits = l.optLong("repaidMinorUnits", 0L),
                                currencyCode = l.getString("currencyCode"),
                                note = l.optString("note", ""),
                                lentDateIso = l.optString("lentDateIso", LocalDate.now().toString()),
                                dueDateIso = l.optString("dueDateIso", ""),
                                status = l.optString("status", LoanEntity.STATUS_ACTIVE),
                                settledDateIso = l.optString("settledDateIso", ""),
                                createdAtEpochMs = l.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                            val key = "${entity.createdAtEpochMs}|${entity.borrowerName}|${entity.principalMinorUnits}|${entity.currencyCode}"
                            val existing = existingLoansByKey[key]
                            if (existing == null) {
                                expenseDao.upsertLoan(entity)
                                existingLoansByKey[key] = entity
                                count++
                            } else if (
                                entity.repaidMinorUnits > existing.repaidMinorUnits ||
                                (entity.status == LoanEntity.STATUS_SETTLED && existing.status != LoanEntity.STATUS_SETTLED)
                            ) {
                                val mergedRepaid = maxOf(existing.repaidMinorUnits, entity.repaidMinorUnits)
                                    .coerceAtMost(existing.principalMinorUnits)
                                val mergedSettled = entity.status == LoanEntity.STATUS_SETTLED ||
                                    mergedRepaid >= existing.principalMinorUnits
                                val merged = existing.copy(
                                    repaidMinorUnits = if (mergedSettled) existing.principalMinorUnits else mergedRepaid,
                                    status = if (mergedSettled) LoanEntity.STATUS_SETTLED else existing.status,
                                    settledDateIso = if (mergedSettled) {
                                        entity.settledDateIso.ifBlank { existing.settledDateIso.ifBlank { LocalDate.now().toString() } }
                                    } else {
                                        existing.settledDateIso
                                    }
                                )
                                expenseDao.upsertLoan(merged)
                                existingLoansByKey[key] = merged
                                count++
                            }
                        }
                    }

                    // Recompute accurate habit streaks from merged habit logs
                    val today = LocalDate.now()
                    val allHabits = focusAndTodoDao.getHabitsSnapshot()
                    val allLogs = focusAndTodoDao.getHabitLogsSnapshot()
                    allHabits.forEach { habit ->
                        val target = habit.targetValue.coerceAtLeast(1)
                        val logsForHabit = allLogs.filter { it.habitId == habit.id }
                        val stats = HabitGrowthMath.computeStats(habit, logsForHabit, today)
                        val latestCompleted = logsForHabit
                            .filter { it.completedValue >= target }
                            .maxOfOrNull { it.localDateIso }
                            .orEmpty()
                        val updatedHabit = habit.copy(
                            lastCompletedDateIso = latestCompleted.ifBlank { habit.lastCompletedDateIso },
                            currentStreak = stats.currentStreak,
                            bestStreak = maxOf(habit.bestStreak, stats.bestStreak)
                        )
                        if (updatedHabit != habit) {
                            focusAndTodoDao.upsertHabit(updatedHabit)
                        }
                    }
                    count
                }

                obj.optJSONObject("preferences")?.let { p ->
                    val name = p.optString("userDisplayName", "").trim()
                    if (name.isNotEmpty()) preferences.updateDisplayName(name)
                    val currency = p.optString("defaultCurrencyCode", "").trim()
                    if (currency.isNotEmpty()) preferences.setDefaultCurrencyCode(currency)
                    if (p.has("grayscaleDuringFocus")) preferences.setGrayscaleDuringFocus(p.optBoolean("grayscaleDuringFocus"))
                    if (p.has("focusSuspendTrackedApps")) preferences.setFocusSuspendTrackedApps(p.optBoolean("focusSuspendTrackedApps"))
                    if (p.has("mindfulFrictionEnabled")) preferences.setMindfulFrictionEnabled(p.optBoolean("mindfulFrictionEnabled"))
                    if (p.has("suppressBlockedNotifications")) preferences.setSuppressBlockedNotifications(p.optBoolean("suppressBlockedNotifications"))
                    if (p.has("biometricLockEnabled")) preferences.setBiometricLockEnabled(p.optBoolean("biometricLockEnabled"))
                    if (p.has("breathArrivalEnabled")) preferences.setBreathArrivalEnabled(p.optBoolean("breathArrivalEnabled"))
                    val timerMin = p.optInt("widgetTimerMinutes", 25)
                    val pomoMin = p.optInt("widgetPomodoroMinutes", 25)
                    val shortMin = p.optInt("widgetShortBreakMinutes", 5)
                    val longMin = p.optInt("widgetLongBreakMinutes", 15)
                    preferences.recordFocusConfig("Timer", timerMin, shortMin, longMin)
                    preferences.recordFocusConfig("Pomodoro", pomoMin, shortMin, longMin)
                    val mode = p.optString("widgetFocusMode", "")
                    if (mode.isNotEmpty()) preferences.setWidgetFocusMode(mode)
                }

                // Re-arm timetable & habit reminders for any newly restored schedule entries
                runCatching {
                    TimetableAlarmScheduler.scheduleNextTimetableAlarm(
                        context,
                        focusAndTodoDao.getTimetableEntriesSnapshot()
                    )
                    TimetableAlarmScheduler.scheduleNextHabitReminder(
                        context,
                        focusAndTodoDao.getHabitsSnapshot(),
                        focusAndTodoDao.getHabitLogsSnapshot()
                    )
                }

                BackupResult(
                    true,
                    if (importedCount == 0) "Already up to date — no new records to restore"
                    else "Restored $importedCount new records"
                )
            } catch (e: Exception) {
                BackupResult(false, "Restore failed (wrong passphrase or invalid file): ${e.message}")
            } finally {
                suppressObserverUntilElapsedMs = SystemClock.elapsedRealtime() + 2_500L
                restoreDepth.decrementAndGet()
            }
        }

    private fun saveBackupToDownloads(content: String, fileName: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Nerd")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create backup file in Downloads/Nerd")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Could not open backup output stream")
            } catch (e: Exception) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                throw e
            }
            "Downloads/Nerd/$fileName"
        } else {
            // Android 8-9: try public Downloads/Nerd, gracefully falling back to app-scoped Downloads
            // if WRITE_EXTERNAL_STORAGE is unavailable.
            val publicTarget = runCatching {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Nerd"
                ).apply { mkdirs() }
                val file = File(dir, fileName)
                FileOutputStream(file).use { it.write(content.toByteArray(Charsets.UTF_8)) }
                file.absolutePath
            }.getOrNull()
            if (publicTarget != null) {
                publicTarget
            } else {
                val fallbackDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                    "Nerd"
                ).apply { mkdirs() }
                val file = File(fallbackDir, fileName)
                FileOutputStream(file).use { it.write(content.toByteArray(Charsets.UTF_8)) }
                file.absolutePath
            }
        }
    }
}
