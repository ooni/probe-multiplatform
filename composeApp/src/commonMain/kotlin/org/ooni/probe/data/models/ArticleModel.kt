package org.ooni.probe.data.models

import androidx.compose.runtime.Immutable
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import org.ooni.probe.shared.today

@Immutable
data class ArticleModel(
    val url: Url,
    val title: String,
    val source: Source,
    val description: String?,
    val imageUrl: String?,
    val time: LocalDateTime,
) {
    data class Url(
        val value: String,
    )

    val isRecent = time.date >= LocalDate.today().minus(7, DateTimeUnit.DAY)

    enum class Source(
        val value: String,
    ) {
        Blog("blog"),
        Finding("finding"),
        Report("report"),
        ;

        companion object {
            fun fromValue(value: String) = entries.firstOrNull { it.value == value }
        }
    }
}
