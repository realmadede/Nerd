package org.commitmentblocker.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseDao
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.FocusAndTodoDao
import org.commitmentblocker.persistence.FocusSessionEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.persistence.RecurringExpenseEntity
import org.commitmentblocker.persistence.TodoTaskEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom
import java.time.LocalDate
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
    val fileName: String = ""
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
    private val focusAndTodoDao: FocusAndTodoDao
) {

    private suspend fun buildEncryptedPayload(passphrase: String): String {
        val payload = JSONObject().apply {
            put("exportedDate", LocalDate.now().toString())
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
                    })
                }
            })
        }
        return BackupCrypto.encrypt(payload.toString(), passphrase)
    }

    suspend fun exportEncryptedBackup(passphrase: String): BackupResult = withContext(Dispatchers.IO) {
        try {
            val encrypted = buildEncryptedPayload(passphrase)
            val fileName = "Nerd-Backup-${LocalDate.now()}.nerdbackup"
            val path = saveBackupToDownloads(encrypted, fileName)
            BackupResult(true, "Backup saved to $path")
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
     */
    suspend fun exportEncryptedBackupToUri(uri: Uri, passphrase: String): BackupResult = withContext(Dispatchers.IO) {
        val target = DriveProviderResolver.resolve(context, uri)
        try {
            val encrypted = buildEncryptedPayload(passphrase)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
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
                message = "Synced to ${target.providerName}",
                providerName = target.providerName,
                fileName = target.fileName
            )
        } catch (e: Exception) {
            BackupResult(
                succeeded = false,
                message = "${target.providerName} sync failed: ${e.message}",
                providerName = target.providerName,
                fileName = target.fileName
            )
        }
    }

    suspend fun importEncryptedBackup(encryptedContent: String, passphrase: String): BackupResult =
        withContext(Dispatchers.IO) {
            try {
                val plain = BackupCrypto.decrypt(encryptedContent, passphrase)
                val obj = JSONObject(plain)
                var importedCount = 0

                val existingExpenses = expenseDao.getAllExpensesSnapshot()
                    .map { "${it.timestampEpochMs}|${it.title}|${it.amountMinorUnits}|${it.currencyCode}" }
                    .toMutableSet()
                val existingIncome = expenseDao.getIncomeSnapshot()
                    .map { "${it.timestampEpochMs}|${it.title}|${it.amountMinorUnits}|${it.currencyCode}" }
                    .toMutableSet()
                val existingRecurring = expenseDao.getRecurringExpensesSnapshot()
                    .map { "${it.title}|${it.amountMinorUnits}|${it.currencyCode}|${it.dayOfMonth}" }
                    .toMutableSet()
                val existingTasks = focusAndTodoDao.getAllTasksSnapshot()
                    .map { "${it.createdAtEpochMs}|${it.title}" }
                    .toMutableSet()
                val existingHabits = focusAndTodoDao.getHabitsSnapshot()
                    .map { it.title.trim().lowercase() }
                    .toMutableSet()
                val existingFocus = focusAndTodoDao.getFocusSessionsSnapshot()
                    .map { "${it.startedAtEpochMs}|${it.endedAtEpochMs}|${it.taskTitle}" }
                    .toMutableSet()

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
                            importedCount++
                        }
                    }
                }
                obj.optJSONArray("budgets")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val b = arr.getJSONObject(i)
                        expenseDao.upsertBudget(
                            ExpenseBudgetEntity(
                                currencyCode = b.getString("currencyCode"),
                                category = b.getString("category"),
                                monthlyLimitMinorUnits = b.getLong("monthlyLimitMinorUnits")
                            )
                        )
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
                            importedCount++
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
                            lastLoggedMonthIso = r.optString("lastLoggedMonthIso", "")
                        )
                        val key = "${entity.title}|${entity.amountMinorUnits}|${entity.currencyCode}|${entity.dayOfMonth}"
                        if (existingRecurring.add(key)) {
                            expenseDao.upsertRecurringExpense(entity)
                            importedCount++
                        }
                    }
                }
                obj.optJSONArray("tasks")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val t = arr.getJSONObject(i)
                        val entity = TodoTaskEntity(
                            title = t.getString("title"),
                            category = t.optString("category", ""),
                            estimatedMinutes = t.optInt("estimatedMinutes", 25),
                            isCompleted = t.optBoolean("isCompleted", false),
                            createdAtEpochMs = t.optLong("createdAtEpochMs", System.currentTimeMillis())
                        )
                        val key = "${entity.createdAtEpochMs}|${entity.title}"
                        if (existingTasks.add(key)) {
                            focusAndTodoDao.insertTask(entity)
                            importedCount++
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
                            currentStreak = h.optInt("currentStreak", 0)
                        )
                        if (existingHabits.add(entity.title.trim().lowercase())) {
                            focusAndTodoDao.upsertHabit(entity)
                            importedCount++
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
                            completionNote = f.optString("completionNote", "")
                        )
                        val key = "${entity.startedAtEpochMs}|${entity.endedAtEpochMs}|${entity.taskTitle}"
                        if (existingFocus.add(key)) {
                            focusAndTodoDao.insertFocusSession(entity)
                            importedCount++
                        }
                    }
                }

                BackupResult(
                    true,
                    if (importedCount == 0) "Already up to date — no new records to restore"
                    else "Restored $importedCount new records"
                )
            } catch (e: Exception) {
                BackupResult(false, "Restore failed (wrong passphrase or invalid file): ${e.message}")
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
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            "Downloads/Nerd/$fileName"
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Nerd"
            ).apply { mkdirs() }
            val file = File(dir, fileName)
            FileOutputStream(file).use { it.write(content.toByteArray(Charsets.UTF_8)) }
            file.absolutePath
        }
    }
}
