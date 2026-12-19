package jm.yardmoney.reminders

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import jm.yardmoney.Prefs
import jm.yardmoney.YardMoneyApplication
import jm.yardmoney.appearancePrefs
import kotlinx.coroutines.CancellationException

/**
 * On payday, a reminder to move the Savings share of the new pay into savings. Once per payday;
 * the note names no amount, as every YardMoney notification keeps figures off the lock screen.
 */
class SavingsReminder(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.appearancePrefs()
        if (!prefs.getBoolean(Prefs.SAVINGS_REMINDER, false)) return Result.success()
        if (
            android.os.Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
        )
            return Result.success()
        return try {
            val app = applicationContext as YardMoneyApplication
            val profile = app.repository.dao.getProfile() ?: return Result.success()
            if (profile.savingsBp <= 0) return Result.success()
            val payday = profile.nextPayday
            if (
                shouldRemind(LocalDate.parse(payday), app.repository.today) &&
                    prefs.getString(Prefs.SAVINGS_REMINDER_DAY, null) != payday
            ) {
                BillReminder.notify(
                    applicationContext,
                    2003,
                    "Payday: move your savings",
                    "Move this pay's savings share into savings.",
                )
                prefs.edit().putString(Prefs.SAVINGS_REMINDER_DAY, payday).apply()
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        /** Payday has come, and not so long ago that the reminder would be stale. */
        internal fun shouldRemind(payday: LocalDate, today: LocalDate) =
            !today.isBefore(payday) && !today.isAfter(payday.plusDays(2))

        fun setEnabled(context: Context, enabled: Boolean) {
            context.appearancePrefs().edit().putBoolean(Prefs.SAVINGS_REMINDER, enabled).apply()
            val manager = WorkManager.getInstance(context)
            if (enabled)
                manager.enqueueUniquePeriodicWork(
                    "savings-reminders",
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<SavingsReminder>(24, TimeUnit.HOURS).build(),
                )
            else {
                manager.cancelUniqueWork("savings-reminders")
                NotificationManagerCompat.from(context).cancel(2003)
            }
        }
    }
}
