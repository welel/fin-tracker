package io.github.welel.fintracker.feature.budget

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.calculate
import io.github.welel.fintracker.domain.formatMinorAmount
import java.math.BigInteger
import java.time.Clock
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

internal const val BUDGET_CHANNEL_ID = "budget"
internal const val BUDGET_MONTH = "io.github.welel.fintracker.BUDGET_MONTH"

@Composable
internal fun BudgetPermission(onGranted: () -> Unit) {
    val context = LocalContext.current
    val request =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) onGranted()
        }
    LaunchedEffect(context) {
        val prefs = context.getSharedPreferences("notification_permissions", Context.MODE_PRIVATE)
        if (
            !prefs.getBoolean(BUDGET_CHANNEL_ID, false) &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
        ) {
            prefs.edit().putBoolean(BUDGET_CHANNEL_ID, true).apply()
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

internal suspend fun observeBudgetNotifications(
    context: Context,
    db: TrackerDatabase,
    repository: TrackerRepository,
    resumes: Flow<Unit>,
    clock: () -> Clock = Clock::systemDefaultZone,
) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    manager.createNotificationChannel(
        NotificationChannel(
            BUDGET_CHANNEL_ID,
            context.getString(R.string.budget_title),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
    )
    val changes =
        db.invalidationTracker.createFlow(
            "setup",
            "accounts",
            "transactions",
            "budgets",
            "budget_limits",
            "exchange_rates",
            emitInitialState = false,
        )
    val months =
        flow {
                while (true) {
                    emit(YearMonth.now(clock()))
                    delay(60_000)
                }
            }
            .distinctUntilChanged()
    merge(changes.map {}, months.map {}, resumes).collect {
        try {
            val month = YearMonth.now(clock())
            repository.evaluateBudgetAlerts(month) { plan, entries, categories, setup, rates ->
                val usage = plan.calculate(entries, rates)
                val locale = context.resources.configuration.locales[0]
                fun money(value: BigInteger) =
                    context.getString(
                        R.string.money_with_currency,
                        formatMinorAmount(
                            value,
                            plan.currency,
                            setup.decimalSeparator,
                            locale,
                            !setup.dontRound,
                        ),
                        plan.currencyCode,
                    )
                val deliver: (String?) -> Boolean = deliver@{ id ->
                    if (
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED ||
                            !manager.areNotificationsEnabled() ||
                            manager.getNotificationChannel(BUDGET_CHANNEL_ID)?.importance ==
                                NotificationManager.IMPORTANCE_NONE
                    )
                        return@deliver false
                    val name =
                        if (id == null) context.getString(R.string.budget_title)
                        else categories.first { it.id == id }.name
                    val title =
                        context.getString(
                            R.string.budget_notice_title,
                            name,
                            month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
                        )
                    val message =
                        if (id == null)
                            context.getString(
                                R.string.budget_notice_total,
                                usage.percent.toString(),
                                money(checkNotNull(usage.spent)),
                                money(plan.amountMinor.toBigInteger()),
                            )
                        else
                            context.getString(
                                R.string.budget_notice_category,
                                money(checkNotNull(usage.categorySpent(id))),
                                money(plan.limits.getValue(id).toBigInteger()),
                            )
                    val launch =
                        context.packageManager.getLaunchIntentForPackage(context.packageName)
                            ?: return@deliver false
                    launch.flags =
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    launch.putExtra(BUDGET_MONTH, month.toString())
                    val open =
                        PendingIntent.getActivity(
                            context,
                            month.year * 12 + month.monthValue,
                            launch,
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                        )
                    val notice =
                        Notification.Builder(context, BUDGET_CHANNEL_ID)
                            .setSmallIcon(R.drawable.symbol_balance_coins)
                            .setContentTitle(title)
                            .setContentText(message)
                            .setStyle(Notification.BigTextStyle().bigText(message))
                            .setContentIntent(open)
                            .setAutoCancel(true)
                            .build()
                    manager.notify(
                        if (id == null) "$month:total" else "$month:$id",
                        if (id == null) 1 else 2,
                        notice,
                    )
                    true
                }
                usage.alerts(setup.budgetNotificationPercent) to deliver
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Budget", "Unable to evaluate budget", e)
        }
    }
}
