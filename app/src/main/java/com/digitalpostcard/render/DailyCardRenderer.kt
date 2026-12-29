package com.digitalpostcard.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.digitalpostcard.config.DeviceConfig
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Deterministic 240x320 renderers for the daily Date Card and Calendar Month Card.
 */
object DailyCardRenderer {

    private val BG_COLOR = Color.WHITE
    private val TEXT_DARK = Color.parseColor("#1F2937")
    private val TEXT_MUTED = Color.parseColor("#6B7280")
    private val DIVIDER_COLOR = Color.parseColor("#E5E7EB")

    fun renderDateCard(
        date: LocalDate,
        quote: DailyQuote,
        accentColorInt: Int = DeviceConfig.DEFAULT_COLOR_INT
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(
            DeviceConfig.CARD_W,
            DeviceConfig.CARD_H,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        canvas.drawColor(BG_COLOR)

        val accent = (accentColorInt and 0x00FFFFFF) or (0xFF shl 24)

        // Subtle outer border frame
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DIVIDER_COLOR
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRect(8f, 8f, DeviceConfig.CARD_W - 8f, DeviceConfig.CARD_H - 8f, borderPaint)

        // Top accent bar + Year
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.FILL
        }
        canvas.drawRect(8f, 8f, DeviceConfig.CARD_W - 8f, 44f, barPaint)

        val yearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.18f
        }
        val yearBaseline = 26f - (yearPaint.descent() + yearPaint.ascent()) / 2f
        canvas.drawText(date.year.toString(), DeviceConfig.CARD_W / 2f, yearBaseline, yearPaint)

        // Side-by-side: Large Bold Day + Month / Weekday
        val dayStr = String.format(Locale.ROOT, "%02d", date.dayOfMonth)
        val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 72f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val sideCenterY = 112f
        val dayBaseline = sideCenterY - (dayPaint.descent() + dayPaint.ascent()) / 2f
        canvas.drawText(dayStr, 118f, dayBaseline, dayPaint)

        // Vertical divider between Day and Month
        val vDivPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            strokeWidth = 3f
        }
        canvas.drawLine(128f, 76f, 128f, 148f, vDivPaint)

        val monthShort = date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).uppercase(Locale.ENGLISH)
        val monthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(monthShort, 138f, 108f, monthPaint)

        val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH).uppercase(Locale.ENGLISH)
        val weekPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(weekday, 138f, 128f, weekPaint)

        // Horizontal rule before quote
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DIVIDER_COLOR
            strokeWidth = 1.5f
        }
        canvas.drawLine(24f, 170f, DeviceConfig.CARD_W - 24f, 170f, rulePaint)

        // Quote of the Day (wrapped)
        val quoteLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.14f
        }
        canvas.drawText("QUOTE OF THE DAY", DeviceConfig.CARD_W / 2f, 192f, quoteLabelPaint)

        val quotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 13f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            textAlign = Paint.Align.CENTER
        }
        val lines = wrapText(quote.text, quotePaint, 192f, maxLines = 5)
        var y = 216f
        for (line in lines) {
            canvas.drawText(line, DeviceConfig.CARD_W / 2f, y, quotePaint)
            y += 17f
        }

        val authorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 10.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("— ${quote.author.take(26)}", DeviceConfig.CARD_W / 2f, DeviceConfig.CARD_H - 22f, authorPaint)

        return bitmap
    }

    fun renderMonthCard(
        date: LocalDate,
        accentColorInt: Int = DeviceConfig.DEFAULT_COLOR_INT
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(
            DeviceConfig.CARD_W,
            DeviceConfig.CARD_H,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        canvas.drawColor(BG_COLOR)

        val accent = (accentColorInt and 0x00FFFFFF) or (0xFF shl 24)

        // Header bar
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.FILL
        }
        canvas.drawRect(8f, 8f, DeviceConfig.CARD_W - 8f, 56f, barPaint)

        val monthName = date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH).uppercase(Locale.ENGLISH)
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
        }
        canvas.drawText(monthName, DeviceConfig.CARD_W / 2f, 30f, headerPaint)

        val yearSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 255, 255, 255)
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.2f
        }
        canvas.drawText(date.year.toString(), DeviceConfig.CARD_W / 2f, 48f, yearSubPaint)

        // Weekday headers (Sun..Sat)
        val weekdays = listOf("S", "M", "T", "W", "T", "F", "S")
        val gridLeft = 16f
        val cellW = (DeviceConfig.CARD_W - 32f) / 7f
        val cellH = 34f
        val weekdayY = 82f

        val weekdayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        weekdays.forEachIndexed { idx, label ->
            val cx = gridLeft + idx * cellW + cellW / 2f
            canvas.drawText(label, cx, weekdayY, weekdayPaint)
        }

        // Calendar grid
        val yearMonth = YearMonth.of(date.year, date.month)
        val firstDay = yearMonth.atDay(1)
        val startCol = if (firstDay.dayOfWeek == DayOfWeek.SUNDAY) 0 else firstDay.dayOfWeek.value
        val daysInMonth = yearMonth.lengthOfMonth()

        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.FILL
        }
        val dayTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13f
            textAlign = Paint.Align.CENTER
        }

        val gridTop = 104f
        for (day in 1..daysInMonth) {
            val offset = startCol + (day - 1)
            val row = offset / 7
            val col = offset % 7
            val cx = gridLeft + col * cellW + cellW / 2f
            val cy = gridTop + row * cellH + cellH / 2f

            if (day == date.dayOfMonth) {
                canvas.drawCircle(cx, cy, 13f, circlePaint)
                dayTextPaint.color = Color.WHITE
                dayTextPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            } else {
                dayTextPaint.color = TEXT_DARK
                dayTextPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val baseline = cy - (dayTextPaint.descent() + dayTextPaint.ascent()) / 2f
            canvas.drawText(day.toString(), cx, baseline, dayTextPaint)
        }

        // Subtle outer border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DIVIDER_COLOR
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRect(RectF(8f, 8f, DeviceConfig.CARD_W - 8f, DeviceConfig.CARD_H - 8f), borderPaint)

        return bitmap
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = StringBuilder()

        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    if (lines.size >= maxLines) return lines
                }
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty() && lines.size < maxLines) {
            lines.add(current.toString())
        }
        return lines
    }
}
