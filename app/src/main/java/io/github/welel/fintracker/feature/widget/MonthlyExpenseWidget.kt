package io.github.welel.fintracker.feature.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import androidx.room.withTransaction
import io.github.welel.fintracker.ACTION_ADD_WIDGET_EXPENSE
import io.github.welel.fintracker.R
import io.github.welel.fintracker.WidgetExpenseActivity
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.formatMinorAmount
import java.time.Clock
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MonthlyExpenseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        refreshAsync(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (
            intent.action == Intent.ACTION_DATE_CHANGED ||
                intent.action == Intent.ACTION_TIME_CHANGED ||
                intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
                intent.action == Intent.ACTION_LOCALE_CHANGED
        ) {
            refreshAsync(context)
        }
    }

    private fun refreshAsync(context: Context) {
        val result = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val database = TrackerDatabase.open(app)
                try {
                    refresh(app, database)
                } finally {
                    database.close()
                }
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        private val refreshMutex = Mutex()

        internal suspend fun refresh(context: Context, database: TrackerDatabase) {
            refreshMutex.withLock {
                val manager = AppWidgetManager.getInstance(context)
                val ids =
                    manager.getAppWidgetIds(
                        ComponentName(context, MonthlyExpenseWidget::class.java)
                    )
                if (ids.isEmpty()) return@withLock

                val label =
                    try {
                        database.withTransaction {
                            val dao = database.trackerDao()
                            val setup =
                                dao.getSetup()
                                    ?: return@withTransaction context.getString(
                                        R.string.widget_setup_required
                                    )
                            val currency = Currency.valueOf(setup.currencyCode)
                            val amount =
                                monthlyExpenseTotal(
                                    dao.getHomeLedger(),
                                    currency,
                                    database.exchangeRateDao().latest()?.toSnapshot()?.rates,
                                    Clock.systemUTC(),
                                    ZoneId.systemDefault(),
                                )
                            if (amount == null) context.getString(R.string.widget_rates_unavailable)
                            else
                                context.getString(
                                    R.string.money_with_currency,
                                    formatMinorAmount(
                                        amount,
                                        currency,
                                        setup.decimalSeparator,
                                        context.resources.configuration.locales[0],
                                        roundToWhole = !setup.dontRound,
                                    ),
                                    currency.name,
                                )
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w("MonthlyExpenseWidget", "Could not read expenses", error)
                        context.getString(R.string.widget_unavailable)
                    }
                val views = RemoteViews(context.packageName, R.layout.widget_monthly_expense)
                views.setTextViewText(R.id.widget_expense_total, label)
                views.setOnClickPendingIntent(
                    R.id.widget_add_expense,
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, WidgetExpenseActivity::class.java)
                            .setAction(ACTION_ADD_WIDGET_EXPENSE),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                manager.updateAppWidget(ids, views)
            }
        }
    }
}
