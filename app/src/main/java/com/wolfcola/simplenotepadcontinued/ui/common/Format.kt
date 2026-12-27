package com.wolfcola.simplenotepadcontinued.ui.common

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import com.wolfcola.simplenotepadcontinued.R

/** Today: only the time. This year: no year. The format follows the language and the 24-hour setting. */
fun formatWhen(context: Context, time: Long, now: Long = System.currentTimeMillis()): String {
    val today = DateUtils.formatDateTime(context, now, DateUtils.FORMAT_NUMERIC_DATE or DateUtils.FORMAT_SHOW_YEAR) ==
        DateUtils.formatDateTime(context, time, DateUtils.FORMAT_NUMERIC_DATE or DateUtils.FORMAT_SHOW_YEAR)
    val clock = DateFormat.getTimeFormat(context).format(time)
    if (today) return context.getString(R.string.today_at, clock)
    return DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME)
}
