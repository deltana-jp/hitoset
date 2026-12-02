package jp.co.deltana.hitoset.data

import android.content.Context
import android.os.Bundle
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import java.util.Locale
import jp.co.deltana.hitoset.model.Kind

fun interface Analytics {
    fun log(event: AnalyticsEvent)
}

object NoOpAnalytics : Analytics {
    override fun log(event: AnalyticsEvent) = Unit
}

enum class ProgressSource { RECORD, DAY, HISTORY }

sealed interface AnalyticsEvent {
    val name: String
    val parameters: Map<String, Any>

    data class ExerciseCreated(val kind: Kind, val unilateral: Boolean) : AnalyticsEvent {
        override val name = "exercise_created"
        override val parameters get() = mapOf(
            "exercise_kind" to kind.name.lowercase(Locale.ROOT),
            "unilateral" to unilateral
        )
    }

    data class SetRecorded(val kind: Kind, val isCustom: Boolean, val isBackfill: Boolean) :
        AnalyticsEvent {
        override val name = "set_recorded"
        override val parameters get() = mapOf(
            "exercise_kind" to kind.name.lowercase(Locale.ROOT),
            "is_custom" to isCustom,
            "is_backfill" to isBackfill
        )
    }

    data class ProgressOpened(val source: ProgressSource, val hasChart: Boolean) : AnalyticsEvent {
        override val name = "progress_opened"
        override val parameters get() = mapOf(
            "source" to source.name.lowercase(Locale.ROOT),
            "has_chart" to hasChart
        )
    }

    data object BackupExported : AnalyticsEvent {
        override val name = "backup_exported"
        override val parameters = emptyMap<String, Any>()
    }

    data object BackupRestored : AnalyticsEvent {
        override val name = "backup_restored"
        override val parameters = emptyMap<String, Any>()
    }

    data object FeedbackOpened : AnalyticsEvent {
        override val name = "feedback_opened"
        override val parameters = emptyMap<String, Any>()
    }
}

class FirebaseAnalyticsTracker(context: Context) : Analytics {
    private val context = context.applicationContext

    override fun log(event: AnalyticsEvent) {
        try {
            if (FirebaseApp.getApps(context).isEmpty()) return
            val parameters = Bundle().apply {
                event.parameters.forEach { (key, value) ->
                    when (value) {
                        is String -> putString(key, value)

                        // Firebase event parameters represent booleans as 0/1 integers.
                        is Boolean -> putLong(key, if (value) 1L else 0L)
                    }
                }
            }
            FirebaseAnalytics.getInstance(context).logEvent(event.name, parameters)
        } catch (_: Exception) {
        }
    }
}
