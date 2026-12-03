package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

/**
 * Native Warm Scholarly Paper Home Screen Widget for MoWu.
 * Displays today's due flashcard count, study streak, and an interactive daily review card
 * supporting flip-to-answer, next-card cycling, and direct launch into MoWu.
 */
class MoWuReviewWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateSingleWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_CYCLE_CARD -> {
                MoWuWidgetSnapshotStore.cycleNextCard(context)
                requestUpdateAll(context)
            }
            ACTION_TOGGLE_ANSWER -> {
                MoWuWidgetSnapshotStore.toggleAnswer(context)
                requestUpdateAll(context)
            }
        }
    }

    companion object {
        const val ACTION_CYCLE_CARD = "com.example.widget.ACTION_CYCLE_CARD"
        const val ACTION_TOGGLE_ANSWER = "com.example.widget.ACTION_TOGGLE_ANSWER"

        fun requestUpdateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, MoWuReviewWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                ids.forEach { id -> updateSingleWidget(context, manager, id) }
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val snap = MoWuWidgetSnapshotStore.readSnapshot(context)
            val views = RemoteViews(context.packageName, R.layout.widget_mowu_review)

            val statsText = "待复习 ${snap.dueCount} · 熟练 ${snap.masteredCount} · 连续 ${snap.streakDays} 天"
            views.setTextViewText(R.id.widget_stats_text, statsText)

            val card = snap.cards.getOrNull(snap.currentIndex)
            if (card != null) {
                views.setTextViewText(
                    R.id.widget_topic_text,
                    "${card.topic} (${snap.currentIndex + 1}/${snap.cards.size})"
                )
                if (snap.showingAnswer) {
                    views.setTextViewText(R.id.widget_card_label, "答案要点")
                    views.setTextViewText(R.id.widget_card_content, card.back.ifBlank { card.front })
                    views.setTextViewText(R.id.widget_flip_button, "看问题")
                } else {
                    views.setTextViewText(R.id.widget_card_label, "每日一卡")
                    views.setTextViewText(R.id.widget_card_content, card.front)
                    views.setTextViewText(R.id.widget_flip_button, "看答案")
                }
            } else {
                views.setTextViewText(R.id.widget_topic_text, "墨悟 · 对话研习室")
                views.setTextViewText(R.id.widget_card_label, "开始沉淀")
                views.setTextViewText(
                    R.id.widget_card_content,
                    "点击打开墨悟，导入一段 AI 对话即可自动生成每日复习卡片。"
                )
                views.setTextViewText(R.id.widget_flip_button, "去导入")
            }

            // Launch app on container / open button tap
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val launchPi = PendingIntent.getActivity(
                context,
                1001,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_open_app_button, launchPi)
            views.setOnClickPendingIntent(R.id.widget_header_row, launchPi)

            // Flip answer action (or open app if no cards yet)
            if (card != null) {
                val flipIntent = Intent(context, MoWuReviewWidgetProvider::class.java).apply {
                    action = ACTION_TOGGLE_ANSWER
                }
                val flipPi = PendingIntent.getBroadcast(
                    context,
                    1002,
                    flipIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_flip_button, flipPi)
                views.setOnClickPendingIntent(R.id.widget_card_box, flipPi)
            } else {
                views.setOnClickPendingIntent(R.id.widget_flip_button, launchPi)
                views.setOnClickPendingIntent(R.id.widget_card_box, launchPi)
            }

            // Next card cycle action
            val cycleIntent = Intent(context, MoWuReviewWidgetProvider::class.java).apply {
                action = ACTION_CYCLE_CARD
            }
            val cyclePi = PendingIntent.getBroadcast(
                context,
                1003,
                cycleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_next_button, cyclePi)

            manager.updateAppWidget(widgetId, views)
        }
    }
}
