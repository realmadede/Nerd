package org.commitmentblocker.expenses

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.commitmentblocker.persistence.AppPreferencesDataStore
import org.commitmentblocker.persistence.ExpenseDao
import org.commitmentblocker.persistence.ExpenseEntity
import java.time.LocalDate
import javax.inject.Inject

/**
 * Opt-in, 100% offline SMS receiver that parses East African mobile money debit SMS
 * locally and posts a 1-tap "Log Expense" notification. Does nothing unless enabled by user.
 */
@AndroidEntryPoint
class MobileMoneySmsReceiver : BroadcastReceiver() {

    @Inject lateinit var preferences: AppPreferencesDataStore

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!preferences.isSmsParserEnabledNow()) return@launch
                val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
                val sender = messages.firstOrNull()?.originatingAddress.orEmpty()
                val fullBody = messages.joinToString(separator = "") { it.messageBody.orEmpty() }

                val parsed = MobileMoneySmsParser.parseDebitSms(sender, fullBody) ?: return@launch
                postLogPromptNotification(context, parsed)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postLogPromptNotification(context: Context, tx: ParsedMobileMoneyTransaction) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Mobile Money Expense Prompts",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        nm.createNotificationChannel(channel)

        val notifId = (System.currentTimeMillis() % 100_000).toInt() + 6000
        val logIntent = Intent(context, LogParsedExpenseReceiver::class.java).apply {
            action = LogParsedExpenseReceiver.ACTION_LOG_EXPENSE
            putExtra(LogParsedExpenseReceiver.EXTRA_TITLE, tx.title)
            putExtra(LogParsedExpenseReceiver.EXTRA_AMOUNT, tx.amountMinorUnits)
            putExtra(LogParsedExpenseReceiver.EXTRA_CURRENCY, tx.currency.code)
            putExtra(LogParsedExpenseReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val logPending = PendingIntent.getBroadcast(
            context,
            notifId,
            logIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val formatted = tx.currency.formatMinorUnits(tx.amountMinorUnits)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle("Log $formatted expense?")
            .setContentText(tx.title)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_input_add, "Log to Nerd", logPending)
            .build()

        nm.notify(notifId, notification)
    }

    companion object {
        private const val CHANNEL_ID = "nerd_sms_expense_prompts"
    }
}

@AndroidEntryPoint
class LogParsedExpenseReceiver : BroadcastReceiver() {

    @Inject lateinit var expenseDao: ExpenseDao

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_LOG_EXPENSE) return
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return
        val amount = intent.getLongExtra(EXTRA_AMOUNT, 0L)
        val currencyCode = intent.getStringExtra(EXTRA_CURRENCY) ?: SupportedCurrency.DEFAULT.code
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        if (amount <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                expenseDao.insertExpense(
                    ExpenseEntity(
                        title = title,
                        amountMinorUnits = amount,
                        currencyCode = currencyCode,
                        category = "Personal",
                        note = "Logged via local SMS parser",
                        timestampEpochMs = System.currentTimeMillis(),
                        localDateIso = LocalDate.now().toString()
                    )
                )
                if (notifId != 0) {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.cancel(notifId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_LOG_EXPENSE = "org.commitmentblocker.expenses.ACTION_LOG_PARSED"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_AMOUNT = "extra_amount"
        const val EXTRA_CURRENCY = "extra_currency"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}
