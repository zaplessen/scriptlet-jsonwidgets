package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Xml
import androidx.core.graphics.PathParser
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Built-in colorful multi-layer vector icon library (24x24 viewBox) for Scriptlet widgets.
 * Call from JS via parent.addIcon(name, color?, size?) or Svg.icon(name, color?).
 */
object WidgetIcons {

    private val aliases = mapOf(
        "lightning" to "bolt",
        "flash" to "bolt",
        "electric" to "bolt",
        "drop" to "water",
        "droplet" to "water",
        "humidity" to "water",
        "flame" to "fire",
        "hot" to "fire",
        "temp" to "thermometer",
        "temperature" to "thermometer",
        "ok" to "check",
        "done" to "check-circle",
        "success" to "check-circle",
        "warning" to "alert",
        "error" to "alert",
        "time" to "clock",
        "alarm" to "clock",
        "stopwatch" to "timer",
        "graph" to "chart",
        "analytics" to "chart",
        "up" to "arrow-up",
        "down" to "arrow-down",
        "left" to "arrow-left",
        "right" to "arrow-right",
        "geo" to "location",
        "pin" to "location",
        "map" to "compass",
        "money" to "wallet",
        "card" to "wallet",
        "btc" to "coin",
        "crypto" to "coin",
        "cloudy" to "cloud",
        "rainy" to "rain",
        "sunny" to "sun",
        "night" to "moon",
        "notification" to "bell",
        "person" to "user",
        "profile" to "user",
        "gear" to "settings",
        "reload" to "refresh",
        "sync" to "refresh",
        "tea" to "coffee",
        "mug" to "coffee",
        "study" to "book",
        "schedule" to "calendar",
        "ai" to "sparkle",
        "magic" to "sparkle",
        "cpu" to "code"
    )

    val availableNames: List<String> = listOf(
        "sun", "moon", "cloud", "rain", "storm", "snow", "wind", "thermometer", "water",
        "leaf", "fire", "bolt", "battery", "wifi", "signal", "code", "terminal", "shield",
        "lock", "clock", "timer", "calendar", "check", "check-circle", "alert", "info",
        "bell", "bookmark", "flag", "target", "chart", "trending-up", "trending-down",
        "wallet", "coin", "compass", "location", "home", "settings", "refresh",
        "play", "pause", "plus", "minus", "arrow-up", "arrow-down", "arrow-left", "arrow-right",
        "star", "heart", "sparkle", "user", "coffee", "book", "music"
    )

    fun resolveSvg(rawName: String?): String {
        val key = rawName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val canonical = aliases[key] ?: key
        return iconMap[canonical] ?: defaultBadgeSvg(canonical)
    }

    private fun defaultBadgeSvg(label: String): String {
        val ch = label.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetterOrDigit() } ?: '✦'
        return """
            <svg viewBox="0 0 24 24">
              <rect x="2" y="2" width="20" height="20" rx="6" fill="#EFF6FF" stroke="#3B82F6" stroke-width="1.5"/>
              <text x="12" y="16" font-size="11" font-weight="bold" text-anchor="middle" fill="#2563EB">$ch</text>
            </svg>
        """.trimIndent()
    }

    private val iconMap: Map<String, String> = mapOf(
        "sun" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="5" fill="#FBBF24" stroke="#F59E0B" stroke-width="1.2"/>
              <g stroke="#F59E0B" stroke-width="2" stroke-linecap="round">
                <line x1="12" y1="2" x2="12" y2="4.5"/>
                <line x1="12" y1="19.5" x2="12" y2="22"/>
                <line x1="2" y1="12" x2="4.5" y2="12"/>
                <line x1="19.5" y1="12" x2="22" y2="12"/>
                <line x1="4.9" y1="4.9" x2="6.7" y2="6.7"/>
                <line x1="17.3" y1="17.3" x2="19.1" y2="19.1"/>
                <line x1="19.1" y1="4.9" x2="17.3" y2="6.7"/>
                <line x1="6.7" y1="17.3" x2="4.9" y2="19.1"/>
              </g>
            </svg>
        """.trimIndent(),

        "moon" to """
            <svg viewBox="0 0 24 24">
              <path d="M20.5 14.5A8.5 8.5 0 0 1 9.5 3.5a8.5 8.5 0 1 0 11 11z" fill="#6366F1" stroke="#4F46E5" stroke-width="1.5" stroke-linejoin="round"/>
              <circle cx="17.5" cy="5.5" r="1.2" fill="#FBBF24"/>
              <circle cx="20" cy="8.5" r="0.8" fill="#FBBF24"/>
            </svg>
        """.trimIndent(),

        "cloud" to """
            <svg viewBox="0 0 24 24">
              <path d="M7 18h10.5a4 4 0 0 0 .5-7.97A5.5 5.5 0 0 0 7.3 8.4 4.5 4.5 0 0 0 7 18z" fill="#93C5FD" stroke="#3B82F6" stroke-width="1.5" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "rain" to """
            <svg viewBox="0 0 24 24">
              <path d="M7 14.5h10a3.5 3.5 0 0 0 .4-6.98 5 5 0 0 0-9.7-1.4A4 4 0 0 0 7 14.5z" fill="#94A3B8" stroke="#64748B" stroke-width="1.4"/>
              <g stroke="#0EA5E9" stroke-width="2" stroke-linecap="round">
                <line x1="8.5" y1="17.5" x2="7.5" y2="20.5"/>
                <line x1="12.5" y1="17.5" x2="11.5" y2="21"/>
                <line x1="16.5" y1="17.5" x2="15.5" y2="20.5"/>
              </g>
            </svg>
        """.trimIndent(),

        "storm" to """
            <svg viewBox="0 0 24 24">
              <path d="M6.5 14h10.5a3.5 3.5 0 0 0 .4-6.98 5 5 0 0 0-9.7-1.4A4 4 0 0 0 6.5 14z" fill="#64748B"/>
              <polygon points="13,12 9,17.5 12,17.5 10.5,22 15.5,16 12.5,16" fill="#FACC15" stroke="#EAB308" stroke-width="0.8" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "snow" to """
            <svg viewBox="0 0 24 24">
              <g stroke="#38BDF8" stroke-width="2" stroke-linecap="round">
                <line x1="12" y1="3" x2="12" y2="21"/>
                <line x1="4.2" y1="7.5" x2="19.8" y2="16.5"/>
                <line x1="19.8" y1="7.5" x2="4.2" y2="16.5"/>
              </g>
              <circle cx="12" cy="12" r="2.2" fill="#BAE6FD" stroke="#0284C7" stroke-width="1.2"/>
            </svg>
        """.trimIndent(),

        "wind" to """
            <svg viewBox="0 0 24 24" fill="none" stroke-width="2" stroke-linecap="round">
              <path d="M3 8h11a2.5 2.5 0 1 0-2.5-2.5" stroke="#38BDF8"/>
              <path d="M3 12h15.5a2.5 2.5 0 1 1-2.5 2.5" stroke="#0EA5E9"/>
              <path d="M3 16h8.5a2 2 0 1 1-2 2" stroke="#0284C7"/>
            </svg>
        """.trimIndent(),

        "thermometer" to """
            <svg viewBox="0 0 24 24">
              <path d="M14 14.76V5a2 2 0 0 0-4 0v9.76a4 4 0 1 0 4 0z" fill="#FEE2E2" stroke="#EF4444" stroke-width="1.6"/>
              <circle cx="12" cy="17.5" r="2.2" fill="#EF4444"/>
              <line x1="12" y1="9" x2="12" y2="16" stroke="#EF4444" stroke-width="2" stroke-linecap="round"/>
            </svg>
        """.trimIndent(),

        "water" to """
            <svg viewBox="0 0 24 24">
              <path d="M12 2.5C12 2.5 5.5 10 5.5 14.5a6.5 6.5 0 0 0 13 0C18.5 10 12 2.5 12 2.5z" fill="#38BDF8" stroke="#0284C7" stroke-width="1.4" stroke-linejoin="round"/>
              <path d="M9 14.5a3 3 0 0 0 3 3" fill="none" stroke="#E0F2FE" stroke-width="1.6" stroke-linecap="round"/>
            </svg>
        """.trimIndent(),

        "leaf" to """
            <svg viewBox="0 0 24 24">
              <path d="M19 4C11 4 5 9.5 5 16.5c0 .9.2 1.8.5 2.5 7 0 13.5-5.5 13.5-15z" fill="#4ADE80" stroke="#16A34A" stroke-width="1.5" stroke-linejoin="round"/>
              <path d="M5 19L15 9" fill="none" stroke="#15803D" stroke-width="1.6" stroke-linecap="round"/>
            </svg>
        """.trimIndent(),

        "fire" to """
            <svg viewBox="0 0 24 24">
              <path d="M12 2.5c2 3.5 6 5.8 6 10.5a6 6 0 1 1-12 0c0-2.4 1.2-4.6 3-6.2-.2 2 .8 3.2 2 3.2-.6-2.5.4-5.2 1-7.5z" fill="#F97316" stroke="#EA580C" stroke-width="1.2" stroke-linejoin="round"/>
              <path d="M12 12c1.2 1.5 2.5 2.7 2.5 4.5a2.5 2.5 0 1 1-5 0c0-1.6 1.2-3 2.5-4.5z" fill="#FACC15"/>
            </svg>
        """.trimIndent(),

        "bolt" to """
            <svg viewBox="0 0 24 24">
              <polygon points="13,2 4,14 11,14 10,22 20,10 13,10" fill="#FACC15" stroke="#EA580C" stroke-width="1.3" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "battery" to """
            <svg viewBox="0 0 24 24">
              <rect x="2.5" y="7" width="16.5" height="10" rx="2.5" fill="#DCFCE7" stroke="#16A34A" stroke-width="1.6"/>
              <rect x="4.5" y="9" width="11" height="6" rx="1.2" fill="#22C55E"/>
              <rect x="20" y="10" width="2" height="4" rx="0.8" fill="#16A34A"/>
            </svg>
        """.trimIndent(),

        "wifi" to """
            <svg viewBox="0 0 24 24" fill="none" stroke="#2563EB" stroke-width="2" stroke-linecap="round">
              <path d="M3 9a13 13 0 0 1 18 0"/>
              <path d="M6.5 12.5a8.5 8.5 0 0 1 11 0"/>
              <path d="M10 16a4 4 0 0 1 4 0"/>
              <circle cx="12" cy="19.2" r="1.4" fill="#2563EB" stroke="none"/>
            </svg>
        """.trimIndent(),

        "signal" to """
            <svg viewBox="0 0 24 24">
              <rect x="3" y="16" width="3.5" height="5" rx="1" fill="#22C55E"/>
              <rect x="8.5" y="12" width="3.5" height="9" rx="1" fill="#22C55E"/>
              <rect x="14" y="8" width="3.5" height="13" rx="1" fill="#10B981"/>
              <rect x="19.5" y="4" width="3.5" height="17" rx="1" fill="#059669"/>
            </svg>
        """.trimIndent(),

        "code" to """
            <svg viewBox="0 0 24 24" fill="none" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
              <polyline points="8,7 3,12 8,17" stroke="#2563EB"/>
              <polyline points="16,7 21,12 16,17" stroke="#7C3AED"/>
              <line x1="14" y1="5" x2="10" y2="19" stroke="#0EA5E9"/>
            </svg>
        """.trimIndent(),

        "terminal" to """
            <svg viewBox="0 0 24 24">
              <rect x="2.5" y="4" width="19" height="16" rx="3" fill="#0F172A" stroke="#334155" stroke-width="1.4"/>
              <polyline points="7,9 11,12 7,15" fill="none" stroke="#34D399" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
              <line x1="12.5" y1="15" x2="17" y2="15" stroke="#38BDF8" stroke-width="2" stroke-linecap="round"/>
            </svg>
        """.trimIndent(),

        "shield" to """
            <svg viewBox="0 0 24 24">
              <path d="M12 2.5L4.5 5.5v6.2c0 4.8 3.2 9.1 7.5 10.3 4.3-1.2 7.5-5.5 7.5-10.3V5.5L12 2.5z" fill="#3B82F6" stroke="#1D4ED8" stroke-width="1.3" stroke-linejoin="round"/>
              <polyline points="9,12.2 11.2,14.5 15.5,9.8" fill="none" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "lock" to """
            <svg viewBox="0 0 24 24">
              <path d="M7.5 10V7.5a4.5 4.5 0 0 1 9 0V10" fill="none" stroke="#64748B" stroke-width="2" stroke-linecap="round"/>
              <rect x="5" y="10" width="14" height="10.5" rx="2.5" fill="#FBBF24" stroke="#D97706" stroke-width="1.3"/>
              <circle cx="12" cy="15" r="1.4" fill="#78350F"/>
            </svg>
        """.trimIndent(),

        "clock" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="9" fill="#EFF6FF" stroke="#2563EB" stroke-width="1.8"/>
              <polyline points="12,7 12,12 15.5,14" fill="none" stroke="#1E40AF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "timer" to """
            <svg viewBox="0 0 24 24">
              <line x1="9.5" y1="3" x2="14.5" y2="3" stroke="#64748B" stroke-width="2" stroke-linecap="round"/>
              <circle cx="12" cy="13.5" r="8" fill="#F0FDF4" stroke="#10B981" stroke-width="1.8"/>
              <line x1="12" y1="13.5" x2="15.5" y2="10" stroke="#059669" stroke-width="2" stroke-linecap="round"/>
              <circle cx="12" cy="13.5" r="1.3" fill="#059669"/>
            </svg>
        """.trimIndent(),

        "calendar" to """
            <svg viewBox="0 0 24 24">
              <rect x="3" y="5" width="18" height="16" rx="2.5" fill="#FFFFFF" stroke="#CBD5E1" stroke-width="1.4"/>
              <path d="M3 7.5A2.5 2.5 0 0 1 5.5 5h13A2.5 2.5 0 0 1 21 7.5V10H3V7.5z" fill="#EF4444"/>
              <line x1="8" y1="3" x2="8" y2="6.5" stroke="#475569" stroke-width="2" stroke-linecap="round"/>
              <line x1="16" y1="3" x2="16" y2="6.5" stroke="#475569" stroke-width="2" stroke-linecap="round"/>
              <rect x="7" y="13" width="3" height="3" rx="0.6" fill="#2563EB"/>
              <rect x="11.5" y="13" width="3" height="3" rx="0.6" fill="#CBD5E1"/>
            </svg>
        """.trimIndent(),

        "check" to """
            <svg viewBox="0 0 24 24">
              <polyline points="4.5,12.5 9.5,17.5 19.5,7" fill="none" stroke="#16A34A" stroke-width="2.8" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "check-circle" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="9.5" fill="#22C55E"/>
              <polyline points="7.5,12.5 10.5,15.5 16.5,9" fill="none" stroke="#FFFFFF" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "alert" to """
            <svg viewBox="0 0 24 24">
              <polygon points="12,3 22,20 2,20" fill="#FACC15" stroke="#CA8A04" stroke-width="1.4" stroke-linejoin="round"/>
              <line x1="12" y1="9.5" x2="12" y2="14.5" stroke="#0F172A" stroke-width="2" stroke-linecap="round"/>
              <circle cx="12" cy="17.2" r="1.1" fill="#0F172A"/>
            </svg>
        """.trimIndent(),

        "info" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="9.5" fill="#3B82F6"/>
              <circle cx="12" cy="8" r="1.2" fill="#FFFFFF"/>
              <line x1="12" y1="11.2" x2="12" y2="16.8" stroke="#FFFFFF" stroke-width="2.2" stroke-linecap="round"/>
            </svg>
        """.trimIndent(),

        "bell" to """
            <svg viewBox="0 0 24 24">
              <path d="M18 16v-5a6 6 0 0 0-12 0v5l-2 2.5h16L18 16z" fill="#FBBF24" stroke="#D97706" stroke-width="1.4" stroke-linejoin="round"/>
              <path d="M10 19a2 2 0 0 0 4 0" fill="#D97706"/>
            </svg>
        """.trimIndent(),

        "bookmark" to """
            <svg viewBox="0 0 24 24">
              <path d="M6 3.5h12a1.5 1.5 0 0 1 1.5 1.5v16l-7.5-4.5L4.5 21V5A1.5 1.5 0 0 1 6 3.5z" fill="#6366F1" stroke="#4F46E5" stroke-width="1.3" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "flag" to """
            <svg viewBox="0 0 24 24">
              <line x1="5.5" y1="3.5" x2="5.5" y2="21" stroke="#475569" stroke-width="2.2" stroke-linecap="round"/>
              <path d="M6 4.5h12l-2.5 4.2 2.5 4.3H6z" fill="#EF4444" stroke="#DC2626" stroke-width="1.2" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "target" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="9.5" fill="#FEE2E2" stroke="#EF4444" stroke-width="1.8"/>
              <circle cx="12" cy="12" r="5.5" fill="#FFFFFF" stroke="#EF4444" stroke-width="1.8"/>
              <circle cx="12" cy="12" r="2.2" fill="#EF4444"/>
            </svg>
        """.trimIndent(),

        "chart" to """
            <svg viewBox="0 0 24 24">
              <rect x="3.5" y="13" width="4" height="7.5" rx="1" fill="#38BDF8"/>
              <rect x="10" y="8" width="4" height="12.5" rx="1" fill="#2563EB"/>
              <rect x="16.5" y="4" width="4" height="16.5" rx="1" fill="#7C3AED"/>
            </svg>
        """.trimIndent(),

        "trending-up" to """
            <svg viewBox="0 0 24 24" fill="none" stroke="#16A34A" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">
              <polyline points="3,17 9.5,10.5 13.5,14.5 21,7"/>
              <polyline points="15.5,7 21,7 21,12.5"/>
            </svg>
        """.trimIndent(),

        "trending-down" to """
            <svg viewBox="0 0 24 24" fill="none" stroke="#EF4444" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">
              <polyline points="3,7 9.5,13.5 13.5,9.5 21,17"/>
              <polyline points="15.5,17 21,17 21,11.5"/>
            </svg>
        """.trimIndent(),

        "wallet" to """
            <svg viewBox="0 0 24 24">
              <rect x="2.5" y="6" width="18" height="13" rx="2.5" fill="#0F766E" stroke="#115E59" stroke-width="1.3"/>
              <rect x="14.5" y="10.5" width="7" height="4.5" rx="1.2" fill="#2DD4BF"/>
              <circle cx="17.2" cy="12.75" r="1" fill="#0F172A"/>
            </svg>
        """.trimIndent(),

        "coin" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="9.5" fill="#FBBF24" stroke="#D97706" stroke-width="1.5"/>
              <circle cx="12" cy="12" r="6.5" fill="#FDE68A"/>
              <text x="12" y="15.5" font-size="10.5" font-weight="bold" text-anchor="middle" fill="#B45309">₽</text>
            </svg>
        """.trimIndent(),

        "compass" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="9.5" fill="#EFF6FF" stroke="#2563EB" stroke-width="1.6"/>
              <polygon points="15.5,8.5 13.2,13.2 8.5,15.5 10.8,10.8" fill="#EF4444"/>
              <polygon points="15.5,8.5 13.2,13.2 10.8,10.8" fill="#1D4ED8"/>
            </svg>
        """.trimIndent(),

        "location" to """
            <svg viewBox="0 0 24 24">
              <path d="M12 2.5a6.8 6.8 0 0 0-6.8 6.8c0 5 6.8 12.2 6.8 12.2s6.8-7.2 6.8-12.2A6.8 6.8 0 0 0 12 2.5z" fill="#EF4444" stroke="#DC2626" stroke-width="1.2"/>
              <circle cx="12" cy="9.2" r="2.5" fill="#FFFFFF"/>
            </svg>
        """.trimIndent(),

        "home" to """
            <svg viewBox="0 0 24 24">
              <polygon points="12,3 3,11 21,11" fill="#3B82F6" stroke="#2563EB" stroke-width="1.2" stroke-linejoin="round"/>
              <rect x="5" y="11" width="14" height="9.5" rx="1.2" fill="#DBEAFE" stroke="#2563EB" stroke-width="1.4"/>
              <rect x="10" y="14.5" width="4" height="6" rx="0.6" fill="#2563EB"/>
            </svg>
        """.trimIndent(),

        "settings" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="12" r="7.5" fill="#E2E8F0" stroke="#64748B" stroke-width="2.2"/>
              <circle cx="12" cy="12" r="3" fill="#FFFFFF" stroke="#475569" stroke-width="1.8"/>
            </svg>
        """.trimIndent(),

        "refresh" to """
            <svg viewBox="0 0 24 24" fill="none" stroke="#2563EB" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M20 11a8 8 0 1 0-2.3 5.7"/>
              <polyline points="20,5 20,11 14,11"/>
            </svg>
        """.trimIndent(),

        "play" to """
            <svg viewBox="0 0 24 24">
              <polygon points="6,4 20,12 6,20" fill="#22C55E" stroke="#16A34A" stroke-width="1.3" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "pause" to """
            <svg viewBox="0 0 24 24">
              <rect x="6" y="4.5" width="4.2" height="15" rx="1.2" fill="#F59E0B"/>
              <rect x="13.8" y="4.5" width="4.2" height="15" rx="1.2" fill="#F59E0B"/>
            </svg>
        """.trimIndent(),

        "plus" to """
            <svg viewBox="0 0 24 24" stroke="#2563EB" stroke-width="2.8" stroke-linecap="round">
              <line x1="12" y1="5" x2="12" y2="19"/>
              <line x1="5" y1="12" x2="19" y2="12"/>
            </svg>
        """.trimIndent(),

        "minus" to """
            <svg viewBox="0 0 24 24" stroke="#64748B" stroke-width="2.8" stroke-linecap="round">
              <line x1="5" y1="12" x2="19" y2="12"/>
            </svg>
        """.trimIndent(),

        "arrow-up" to """
            <svg viewBox="0 0 24 24" fill="none" stroke="#16A34A" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
              <line x1="12" y1="19" x2="12" y2="5"/>
              <polyline points="6,11 12,5 18,11"/>
            </svg>
        """.trimIndent(),

        "arrow-down" to """
            <svg viewBox="0 0 24 24" fill="none" stroke="#EF4444" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
              <line x1="12" y1="5" x2="12" y2="19"/>
              <polyline points="6,13 12,19 18,13"/>
            </svg>
        """.trimIndent(),

        "arrow-left" to """
            <svg viewBox="0 0 24 24" fill="none" stroke="#334155" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
              <line x1="19" y1="12" x2="5" y2="12"/>
              <polyline points="11,6 5,12 11,18"/>
            </svg>
        """.trimIndent(),

        "arrow-right" to """
            <svg viewBox="0 0 24 24" fill="none" stroke="#334155" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
              <line x1="5" y1="12" x2="19" y2="12"/>
              <polyline points="13,6 19,12 13,18"/>
            </svg>
        """.trimIndent(),

        "star" to """
            <svg viewBox="0 0 24 24">
              <polygon points="12,2.5 14.9,8.6 21.6,9.5 16.7,14.2 17.9,20.9 12,17.7 6.1,20.9 7.3,14.2 2.4,9.5 9.1,8.6" fill="#FACC15" stroke="#EAB308" stroke-width="1.3" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "heart" to """
            <svg viewBox="0 0 24 24">
              <path d="M12 20.5s-7.5-4.7-9.2-9C1.5 8 4 4.5 7.6 4.5c2 0 3.6 1.1 4.4 2.6.8-1.5 2.4-2.6 4.4-2.6 3.6 0 6.1 3.5 4.8 7-1.7 4.3-9.2 9-9.2 9z" fill="#F43F5E" stroke="#E11D48" stroke-width="1.2" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "sparkle" to """
            <svg viewBox="0 0 24 24">
              <path d="M12 2.5L14.3 9.7 21.5 12l-7.2 2.3L12 21.5l-2.3-7.2L2.5 12l7.2-2.3z" fill="#8B5CF6" stroke="#7C3AED" stroke-width="1.1" stroke-linejoin="round"/>
              <circle cx="19" cy="5.5" r="1.4" fill="#F59E0B"/>
            </svg>
        """.trimIndent(),

        "user" to """
            <svg viewBox="0 0 24 24">
              <circle cx="12" cy="8" r="4" fill="#3B82F6"/>
              <path d="M4.5 20c.8-4 3.8-6 7.5-6s6.7 2 7.5 6z" fill="#60A5FA"/>
            </svg>
        """.trimIndent(),

        "coffee" to """
            <svg viewBox="0 0 24 24">
              <path d="M4.5 9h11v6.5a4.5 4.5 0 0 1-4.5 4.5H9a4.5 4.5 0 0 1-4.5-4.5V9z" fill="#92400E" stroke="#78350F" stroke-width="1.4"/>
              <path d="M15.5 10.5H18a2.2 2.2 0 0 1 0 4.4h-2.5" fill="none" stroke="#78350F" stroke-width="1.8"/>
              <line x1="8" y1="4.5" x2="8" y2="6.8" stroke="#CBD5E1" stroke-width="1.8" stroke-linecap="round"/>
              <line x1="12" y1="4" x2="12" y2="6.8" stroke="#CBD5E1" stroke-width="1.8" stroke-linecap="round"/>
            </svg>
        """.trimIndent(),

        "book" to """
            <svg viewBox="0 0 24 24">
              <path d="M4 5.5A2.5 2.5 0 0 1 6.5 3H12v16.5H6.5A2.5 2.5 0 0 0 4 21V5.5z" fill="#60A5FA" stroke="#2563EB" stroke-width="1.4" stroke-linejoin="round"/>
              <path d="M20 5.5A2.5 2.5 0 0 0 17.5 3H12v16.5h5.5A2.5 2.5 0 0 1 20 21V5.5z" fill="#93C5FD" stroke="#2563EB" stroke-width="1.4" stroke-linejoin="round"/>
            </svg>
        """.trimIndent(),

        "music" to """
            <svg viewBox="0 0 24 24">
              <path d="M9 17V5.5l10-2V15" fill="none" stroke="#EC4899" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>
              <circle cx="6.5" cy="17.5" r="2.8" fill="#EC4899"/>
              <circle cx="16.5" cy="15.5" r="2.8" fill="#A855F7"/>
            </svg>
        """.trimIndent()
    )
}

/**
 * Pure Android Canvas SVG vector rasterizer supporting viewBox, transforms, gradients,
 * CSS style="" attributes, path data, shapes, polylines/polygons, and text.
 */
object SvgRasterizer {

    private data class GradientStop(
        val offset: Float,
        val color: Int
    )

    private data class GradientDef(
        val id: String,
        val isRadial: Boolean,
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val cx: Float,
        val cy: Float,
        val r: Float,
        val userSpaceOnUse: Boolean,
        val stops: List<GradientStop>
    )

    private sealed interface PaintSpec {
        data object Inherit : PaintSpec
        data object None : PaintSpec
        data class Solid(val color: Int) : PaintSpec
        data object CurrentColor : PaintSpec
        data class UrlRef(val id: String) : PaintSpec
    }

    private data class StyleAttrs(
        val fill: PaintSpec = PaintSpec.Inherit,
        val stroke: PaintSpec = PaintSpec.Inherit,
        val strokeWidth: Float? = null,
        val fillOpacity: Float? = null,
        val strokeOpacity: Float? = null,
        val opacity: Float = 1f,
        val fillRule: Path.FillType? = null,
        val strokeCap: Paint.Cap? = null,
        val strokeJoin: Paint.Join? = null,
        val color: Int? = null,
        val hidden: Boolean = false
    )

    private data class ResolvedStyle(
        val fill: PaintSpec = PaintSpec.Solid(Color.BLACK),
        val stroke: PaintSpec = PaintSpec.None,
        val strokeWidth: Float = 1f,
        val fillOpacity: Float = 1f,
        val strokeOpacity: Float = 1f,
        val opacity: Float = 1f,
        val fillRule: Path.FillType = Path.FillType.WINDING,
        val strokeCap: Paint.Cap = Paint.Cap.BUTT,
        val strokeJoin: Paint.Join = Paint.Join.MITER,
        val color: Int = Color.BLACK
    )

    private sealed class SvgNode {
        abstract val attrs: StyleAttrs
        abstract val transform: Matrix?

        data class Group(
            override val attrs: StyleAttrs,
            override val transform: Matrix?,
            val children: List<SvgNode>
        ) : SvgNode()

        data class PathElem(
            override val attrs: StyleAttrs,
            override val transform: Matrix?,
            val d: String
        ) : SvgNode()

        data class RectElem(
            override val attrs: StyleAttrs,
            override val transform: Matrix?,
            val x: Float,
            val y: Float,
            val w: Float,
            val h: Float,
            val rx: Float,
            val ry: Float
        ) : SvgNode()

        data class CircleElem(
            override val attrs: StyleAttrs,
            override val transform: Matrix?,
            val cx: Float,
            val cy: Float,
            val r: Float
        ) : SvgNode()

        data class EllipseElem(
            override val attrs: StyleAttrs,
            override val transform: Matrix?,
            val cx: Float,
            val cy: Float,
            val rx: Float,
            val ry: Float
        ) : SvgNode()

        data class LineElem(
            override val attrs: StyleAttrs,
            override val transform: Matrix?,
            val x1: Float,
            val y1: Float,
            val x2: Float,
            val y2: Float
        ) : SvgNode()

        data class PolyElem(
            override val attrs: StyleAttrs,
            override val transform: Matrix?,
            val points: List<Pair<Float, Float>>,
            val closed: Boolean
        ) : SvgNode()

        data class TextElem(
            override val attrs: StyleAttrs,
            override val transform: Matrix?,
            val x: Float,
            val y: Float,
            val fontSize: Float,
            val fontWeight: String,
            val anchor: String,
            val text: String
        ) : SvgNode()
    }

    private data class ParsedSvgDocument(
        val vbX: Float,
        val vbY: Float,
        val vbW: Float,
        val vbH: Float,
        val gradients: Map<String, GradientDef>,
        val root: SvgNode.Group
    )

    fun renderToBitmap(
        rawSvg: String,
        iconName: String? = null,
        widthPx: Int,
        heightPx: Int,
        tintColor: Int? = null
    ): Bitmap {
        val w = widthPx.coerceAtLeast(8)
        val h = heightPx.coerceAtLeast(8)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawSvg(
            canvas = canvas,
            rawSvg = rawSvg,
            iconName = iconName,
            target = RectF(0f, 0f, w.toFloat(), h.toFloat()),
            tintColor = tintColor
        )
        return bitmap
    }

    fun drawSvg(
        canvas: Canvas,
        rawSvg: String,
        iconName: String? = null,
        target: RectF,
        tintColor: Int? = null
    ) {
        if (target.width() <= 0f || target.height() <= 0f) return
        val source = resolveSourceMarkup(rawSvg, iconName)
        val doc = parseDocument(source) ?: return
        if (doc.vbW <= 0f || doc.vbH <= 0f) return

        val saved = canvas.save()
        canvas.clipRect(target)

        val scaleX = target.width() / doc.vbW
        val scaleY = target.height() / doc.vbH
        val uniformScale = min(scaleX, scaleY)
        val dx = target.left + (target.width() - doc.vbW * uniformScale) / 2f - doc.vbX * uniformScale
        val dy = target.top + (target.height() - doc.vbH * uniformScale) / 2f - doc.vbY * uniformScale

        canvas.translate(dx, dy)
        canvas.scale(uniformScale, uniformScale)

        val baseStyle = ResolvedStyle(
            color = tintColor ?: Color.BLACK
        )
        renderNode(
            canvas = canvas,
            node = doc.root,
            parentStyle = baseStyle,
            gradients = doc.gradients,
            tintColor = tintColor,
            strokeScaleAdjust = 1f
        )

        canvas.restoreToCount(saved)
    }

    private fun resolveSourceMarkup(rawSvg: String, iconName: String?): String {
        val trimmed = rawSvg.trim()
        if (trimmed.isNotEmpty()) {
            return if (trimmed.startsWith("<")) {
                trimmed
            } else {
                """<svg viewBox="0 0 24 24"><path d="${escapeXmlAttr(trimmed)}"/></svg>"""
            }
        }
        return WidgetIcons.resolveSvg(iconName)
    }

    private fun parseDocument(markup: String): ParsedSvgDocument? {
        return try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(markup))

            var vbX = 0f
            var vbY = 0f
            var vbW = 24f
            var vbH = 24f
            var hasSvgRoot = false

            val gradients = mutableMapOf<String, GradientDef>()
            var rootGroupAttrs = StyleAttrs()
            val rootChildren = mutableListOf<SvgNode>()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val tag = localTagName(parser.name)
                    if (tag == "svg") {
                        hasSvgRoot = true
                        val attrMap = readAttributes(parser)
                        rootGroupAttrs = parseStyleAttrs(attrMap)
                        val vb = parseFloatList(attrMap["viewbox"])
                        if (vb.size >= 4 && vb[2] > 0f && vb[3] > 0f) {
                            vbX = vb[0]
                            vbY = vb[1]
                            vbW = vb[2]
                            vbH = vb[3]
                        } else {
                            val pw = parseDimension(attrMap["width"])
                            val ph = parseDimension(attrMap["height"])
                            if (pw != null && pw > 0f) vbW = pw
                            if (ph != null && ph > 0f) vbH = ph
                        }
                        parseChildrenInto(parser, "svg", rootChildren, gradients)
                        break
                    }
                }
                event = parser.next()
            }

            if (!hasSvgRoot) return null
            ParsedSvgDocument(
                vbX = vbX,
                vbY = vbY,
                vbW = vbW,
                vbH = vbH,
                gradients = gradients,
                root = SvgNode.Group(attrs = rootGroupAttrs, transform = null, children = rootChildren)
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseChildrenInto(
        parser: XmlPullParser,
        containerTag: String,
        target: MutableList<SvgNode>,
        gradients: MutableMap<String, GradientDef>
    ) {
        var depth = 1
        while (depth > 0) {
            val event = parser.next()
            when (event) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.START_TAG -> {
                    val tag = localTagName(parser.name)
                    val attrMap = readAttributes(parser)
                    val styleAttrs = parseStyleAttrs(attrMap)
                    val transform = parseTransform(attrMap["transform"])
                    when (tag) {
                        "defs" -> {
                            val dummy = mutableListOf<SvgNode>()
                            parseChildrenInto(parser, "defs", dummy, gradients)
                        }
                        "lineargradient", "radialgradient" -> {
                            val isRadial = tag == "radialgradient"
                            val id = attrMap["id"].orEmpty().trim()
                            val stops = parseGradientStops(parser, tag)
                            if (id.isNotEmpty() && stops.isNotEmpty()) {
                                gradients[id] = GradientDef(
                                    id = id,
                                    isRadial = isRadial,
                                    x1 = parsePercentOrFloat(attrMap["x1"], 0f),
                                    y1 = parsePercentOrFloat(attrMap["y1"], 0f),
                                    x2 = parsePercentOrFloat(attrMap["x2"], if (isRadial) 0f else 1f),
                                    y2 = parsePercentOrFloat(attrMap["y2"], 0f),
                                    cx = parsePercentOrFloat(attrMap["cx"], 0.5f),
                                    cy = parsePercentOrFloat(attrMap["cy"], 0.5f),
                                    r = parsePercentOrFloat(attrMap["r"], 0.5f),
                                    userSpaceOnUse = attrMap["gradientunits"]?.equals("userSpaceOnUse", ignoreCase = true) == true,
                                    stops = stops
                                )
                            }
                        }
                        "g" -> {
                            val sub = mutableListOf<SvgNode>()
                            parseChildrenInto(parser, "g", sub, gradients)
                            target.add(SvgNode.Group(styleAttrs, transform, sub))
                        }
                        "path" -> {
                            val d = attrMap["d"].orEmpty()
                            skipTag(parser)
                            if (d.isNotBlank()) {
                                target.add(SvgNode.PathElem(styleAttrs, transform, d))
                            }
                        }
                        "rect" -> {
                            skipTag(parser)
                            target.add(
                                SvgNode.RectElem(
                                    attrs = styleAttrs,
                                    transform = transform,
                                    x = parseDimension(attrMap["x"]) ?: 0f,
                                    y = parseDimension(attrMap["y"]) ?: 0f,
                                    w = parseDimension(attrMap["width"]) ?: 0f,
                                    h = parseDimension(attrMap["height"]) ?: 0f,
                                    rx = parseDimension(attrMap["rx"]) ?: parseDimension(attrMap["ry"]) ?: 0f,
                                    ry = parseDimension(attrMap["ry"]) ?: parseDimension(attrMap["rx"]) ?: 0f
                                )
                            )
                        }
                        "circle" -> {
                            skipTag(parser)
                            target.add(
                                SvgNode.CircleElem(
                                    attrs = styleAttrs,
                                    transform = transform,
                                    cx = parseDimension(attrMap["cx"]) ?: 0f,
                                    cy = parseDimension(attrMap["cy"]) ?: 0f,
                                    r = parseDimension(attrMap["r"]) ?: 0f
                                )
                            )
                        }
                        "ellipse" -> {
                            skipTag(parser)
                            target.add(
                                SvgNode.EllipseElem(
                                    attrs = styleAttrs,
                                    transform = transform,
                                    cx = parseDimension(attrMap["cx"]) ?: 0f,
                                    cy = parseDimension(attrMap["cy"]) ?: 0f,
                                    rx = parseDimension(attrMap["rx"]) ?: 0f,
                                    ry = parseDimension(attrMap["ry"]) ?: 0f
                                )
                            )
                        }
                        "line" -> {
                            skipTag(parser)
                            target.add(
                                SvgNode.LineElem(
                                    attrs = styleAttrs,
                                    transform = transform,
                                    x1 = parseDimension(attrMap["x1"]) ?: 0f,
                                    y1 = parseDimension(attrMap["y1"]) ?: 0f,
                                    x2 = parseDimension(attrMap["x2"]) ?: 0f,
                                    y2 = parseDimension(attrMap["y2"]) ?: 0f
                                )
                            )
                        }
                        "polyline", "polygon" -> {
                            skipTag(parser)
                            val pts = parsePointPairs(attrMap["points"].orEmpty())
                            if (pts.isNotEmpty()) {
                                target.add(
                                    SvgNode.PolyElem(
                                        attrs = styleAttrs,
                                        transform = transform,
                                        points = pts,
                                        closed = (tag == "polygon")
                                    )
                                )
                            }
                        }
                        "text" -> {
                            val textContent = readTextInsideTag(parser).trim()
                            if (textContent.isNotEmpty()) {
                                target.add(
                                    SvgNode.TextElem(
                                        attrs = styleAttrs,
                                        transform = transform,
                                        x = parseDimension(attrMap["x"]) ?: 0f,
                                        y = parseDimension(attrMap["y"]) ?: 0f,
                                        fontSize = parseDimension(attrMap["font-size"]) ?: 12f,
                                        fontWeight = attrMap["font-weight"].orEmpty(),
                                        anchor = attrMap["text-anchor"].orEmpty().lowercase(Locale.ROOT),
                                        text = textContent
                                    )
                                )
                            }
                        }
                        else -> {
                            skipTag(parser)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (localTagName(parser.name) == containerTag) {
                        depth--
                    }
                }
            }
        }
    }

    private fun parseGradientStops(parser: XmlPullParser, gradTag: String): List<GradientStop> {
        val stops = mutableListOf<GradientStop>()
        var depth = 1
        while (depth > 0) {
            val event = parser.next()
            when (event) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG -> {
                    val t = localTagName(parser.name)
                    if (t == "stop") {
                        val attrs = readAttributes(parser)
                        val offset = parsePercentOrFloat(attrs["offset"], 0f).coerceIn(0f, 1f)
                        val baseColor = parseSvgColor(attrs["stop-color"]) ?: Color.BLACK
                        val op = (attrs["stop-opacity"]?.toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
                        val finalCol = applyAlpha(baseColor, op)
                        stops.add(GradientStop(offset, finalCol))
                        skipTag(parser)
                    } else {
                        depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (localTagName(parser.name) == gradTag) {
                        depth--
                    } else if (localTagName(parser.name) != "stop") {
                        depth--
                    }
                }
            }
        }
        return stops.sortedBy { it.offset }
    }

    private fun readTextInsideTag(parser: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            val event = parser.next()
            when (event) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.TEXT -> sb.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> depth--
            }
        }
        return sb.toString()
    }

    private fun skipTag(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
            }
        }
    }

    private fun renderNode(
        canvas: Canvas,
        node: SvgNode,
        parentStyle: ResolvedStyle,
        gradients: Map<String, GradientDef>,
        tintColor: Int?,
        strokeScaleAdjust: Float
    ) {
        if (node.attrs.hidden) return
        val style = mergeStyle(parentStyle, node.attrs)
        val saved = canvas.save()
        if (node.transform != null) {
            canvas.concat(node.transform)
        }

        when (node) {
            is SvgNode.Group -> {
                node.children.forEach { child ->
                    renderNode(canvas, child, style, gradients, tintColor, strokeScaleAdjust)
                }
            }

            is SvgNode.PathElem -> {
                val path = runCatching { PathParser.createPathFromPathData(node.d) }.getOrNull()
                if (path != null) {
                    path.fillType = style.fillRule
                    drawStyledPath(canvas, path, style, gradients, tintColor)
                }
            }

            is SvgNode.RectElem -> {
                if (node.w > 0f && node.h > 0f) {
                    val path = Path()
                    val rect = RectF(node.x, node.y, node.x + node.w, node.y + node.h)
                    if (node.rx > 0f || node.ry > 0f) {
                        path.addRoundRect(rect, node.rx, node.ry, Path.Direction.CW)
                    } else {
                        path.addRect(rect, Path.Direction.CW)
                    }
                    drawStyledPath(canvas, path, style, gradients, tintColor)
                }
            }

            is SvgNode.CircleElem -> {
                if (node.r > 0f) {
                    val path = Path().apply { addCircle(node.cx, node.cy, node.r, Path.Direction.CW) }
                    drawStyledPath(canvas, path, style, gradients, tintColor)
                }
            }

            is SvgNode.EllipseElem -> {
                if (node.rx > 0f && node.ry > 0f) {
                    val path = Path().apply {
                        addOval(
                            RectF(node.cx - node.rx, node.cy - node.ry, node.cx + node.rx, node.cy + node.ry),
                            Path.Direction.CW
                        )
                    }
                    drawStyledPath(canvas, path, style, gradients, tintColor)
                }
            }

            is SvgNode.LineElem -> {
                val path = Path().apply {
                    moveTo(node.x1, node.y1)
                    lineTo(node.x2, node.y2)
                }
                // Lines shouldn't fill, only stroke
                drawStyledPath(canvas, path, style.copy(fill = PaintSpec.None), gradients, tintColor)
            }

            is SvgNode.PolyElem -> {
                if (node.points.size >= 2) {
                    val path = Path().apply {
                        moveTo(node.points[0].first, node.points[0].second)
                        for (i in 1 until node.points.size) {
                            lineTo(node.points[i].first, node.points[i].second)
                        }
                        if (node.closed) close()
                    }
                    path.fillType = style.fillRule
                    drawStyledPath(canvas, path, style, gradients, tintColor)
                }
            }

            is SvgNode.TextElem -> {
                val fillPaint = buildPaint(
                    spec = style.fill,
                    alphaFactor = style.opacity * style.fillOpacity,
                    isStroke = false,
                    style = style,
                    bounds = RectF(node.x - 50f, node.y - node.fontSize, node.x + 50f, node.y + 10f),
                    gradients = gradients,
                    tintColor = tintColor
                )
                if (fillPaint != null) {
                    fillPaint.textSize = node.fontSize.coerceAtLeast(4f)
                    fillPaint.typeface = if (node.fontWeight.contains("bold", ignoreCase = true) ||
                        (node.fontWeight.toIntOrNull() ?: 400) >= 600
                    ) {
                        Typeface.DEFAULT_BOLD
                    } else {
                        Typeface.SANS_SERIF
                    }
                    fillPaint.textAlign = when (node.anchor) {
                        "middle", "center" -> Paint.Align.CENTER
                        "end", "right" -> Paint.Align.RIGHT
                        else -> Paint.Align.LEFT
                    }
                    canvas.drawText(node.text, node.x, node.y, fillPaint)
                }
            }
        }

        canvas.restoreToCount(saved)
    }

    private fun drawStyledPath(
        canvas: Canvas,
        path: Path,
        style: ResolvedStyle,
        gradients: Map<String, GradientDef>,
        tintColor: Int?
    ) {
        val bounds = RectF()
        path.computeBounds(bounds, true)

        buildPaint(
            spec = style.fill,
            alphaFactor = style.opacity * style.fillOpacity,
            isStroke = false,
            style = style,
            bounds = bounds,
            gradients = gradients,
            tintColor = tintColor
        )?.let { canvas.drawPath(path, it) }

        buildPaint(
            spec = style.stroke,
            alphaFactor = style.opacity * style.strokeOpacity,
            isStroke = true,
            style = style,
            bounds = bounds,
            gradients = gradients,
            tintColor = tintColor
        )?.let { canvas.drawPath(path, it) }
    }

    private fun buildPaint(
        spec: PaintSpec,
        alphaFactor: Float,
        isStroke: Boolean,
        style: ResolvedStyle,
        bounds: RectF,
        gradients: Map<String, GradientDef>,
        tintColor: Int?
    ): Paint? {
        val alpha = alphaFactor.coerceIn(0f, 1f)
        if (alpha <= 0.001f) return null
        if (isStroke && style.strokeWidth <= 0f) return null

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = if (isStroke) Paint.Style.STROKE else Paint.Style.FILL
            if (isStroke) {
                strokeWidth = style.strokeWidth
                strokeCap = style.strokeCap
                strokeJoin = style.strokeJoin
            }
        }

        when (spec) {
            PaintSpec.None, PaintSpec.Inherit -> return null
            PaintSpec.CurrentColor -> {
                val base = tintColor ?: style.color
                paint.color = applyAlpha(base, alpha)
            }
            is PaintSpec.Solid -> {
                val base = tintColor ?: spec.color
                val specAlpha = (Color.alpha(spec.color) / 255f) * alpha
                paint.color = applyAlpha(base, specAlpha)
            }
            is PaintSpec.UrlRef -> {
                val g = gradients[spec.id]
                if (g == null || g.stops.isEmpty()) return null
                if (tintColor != null) {
                    paint.color = applyAlpha(tintColor, alpha)
                } else {
                    val colors = g.stops.map { applyAlpha(it.color, alpha) }.toIntArray()
                    val positions = g.stops.map { it.offset }.toFloatArray()
                    paint.shader = if (g.isRadial) {
                        val cx = if (g.userSpaceOnUse) g.cx else bounds.left + bounds.width() * g.cx
                        val cy = if (g.userSpaceOnUse) g.cy else bounds.top + bounds.height() * g.cy
                        val rad = (if (g.userSpaceOnUse) g.r else max(bounds.width(), bounds.height()) * g.r).coerceAtLeast(1f)
                        RadialGradient(cx, cy, rad, colors, positions, Shader.TileMode.CLAMP)
                    } else {
                        val x1 = if (g.userSpaceOnUse) g.x1 else bounds.left + bounds.width() * g.x1
                        val y1 = if (g.userSpaceOnUse) g.y1 else bounds.top + bounds.height() * g.y1
                        val x2 = if (g.userSpaceOnUse) g.x2 else bounds.left + bounds.width() * g.x2
                        val y2 = if (g.userSpaceOnUse) g.y2 else bounds.top + bounds.height() * g.y2
                        LinearGradient(x1, y1, x2, y2, colors, positions, Shader.TileMode.CLAMP)
                    }
                }
            }
        }
        return paint
    }

    private fun readAttributes(parser: XmlPullParser): Map<String, String> {
        val map = linkedMapOf<String, String>()
        for (i in 0 until parser.attributeCount) {
            val k = localTagName(parser.getAttributeName(i))
            val v = parser.getAttributeValue(i).orEmpty()
            map[k] = v
        }
        val inlineStyle = map["style"]
        if (!inlineStyle.isNullOrBlank()) {
            inlineStyle.split(';').forEach { decl ->
                val idx = decl.indexOf(':')
                if (idx > 0) {
                    val k = decl.substring(0, idx).trim().lowercase(Locale.ROOT)
                    val v = decl.substring(idx + 1).trim()
                    if (k.isNotEmpty()) map[k] = v
                }
            }
        }
        return map
    }

    private fun parseStyleAttrs(attrs: Map<String, String>): StyleAttrs {
        val displayNone = attrs["display"]?.equals("none", ignoreCase = true) == true
        val visHidden = attrs["visibility"]?.let {
            it.equals("hidden", ignoreCase = true) || it.equals("collapse", ignoreCase = true)
        } == true

        val fillSpec = attrs["fill"]?.let(::parsePaintSpec) ?: PaintSpec.Inherit
        val strokeSpec = attrs["stroke"]?.let(::parsePaintSpec) ?: PaintSpec.Inherit
        val sw = parseDimension(attrs["stroke-width"])
        val op = attrs["opacity"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f
        val fop = attrs["fill-opacity"]?.toFloatOrNull()?.coerceIn(0f, 1f)
        val sop = attrs["stroke-opacity"]?.toFloatOrNull()?.coerceIn(0f, 1f)
        val fr = attrs["fill-rule"]?.lowercase(Locale.ROOT)?.let {
            if (it == "evenodd") Path.FillType.EVEN_ODD else Path.FillType.WINDING
        }
        val cap = attrs["stroke-linecap"]?.lowercase(Locale.ROOT)?.let {
            when (it) {
                "round" -> Paint.Cap.ROUND
                "square" -> Paint.Cap.SQUARE
                else -> Paint.Cap.BUTT
            }
        }
        val join = attrs["stroke-linejoin"]?.lowercase(Locale.ROOT)?.let {
            when (it) {
                "round" -> Paint.Join.ROUND
                "bevel" -> Paint.Join.BEVEL
                else -> Paint.Join.MITER
            }
        }
        val color = attrs["color"]?.let(::parseSvgColor)
        return StyleAttrs(
            fill = fillSpec,
            stroke = strokeSpec,
            strokeWidth = sw,
            fillOpacity = fop,
            strokeOpacity = sop,
            opacity = op,
            fillRule = fr,
            strokeCap = cap,
            strokeJoin = join,
            color = color,
            hidden = displayNone || visHidden
        )
    }

    private fun mergeStyle(parent: ResolvedStyle, child: StyleAttrs): ResolvedStyle {
        return ResolvedStyle(
            fill = if (child.fill is PaintSpec.Inherit) parent.fill else child.fill,
            stroke = if (child.stroke is PaintSpec.Inherit) parent.stroke else child.stroke,
            strokeWidth = child.strokeWidth ?: parent.strokeWidth,
            fillOpacity = child.fillOpacity ?: parent.fillOpacity,
            strokeOpacity = child.strokeOpacity ?: parent.strokeOpacity,
            opacity = (parent.opacity * child.opacity).coerceIn(0f, 1f),
            fillRule = child.fillRule ?: parent.fillRule,
            strokeCap = child.strokeCap ?: parent.strokeCap,
            strokeJoin = child.strokeJoin ?: parent.strokeJoin,
            color = child.color ?: parent.color
        )
    }

    private fun parsePaintSpec(raw: String): PaintSpec {
        val trimmed = raw.trim()
        val low = trimmed.lowercase(Locale.ROOT)
        if (low == "none" || low == "transparent") return PaintSpec.None
        if (low == "currentcolor") return PaintSpec.CurrentColor
        if (low.startsWith("url(")) {
            val refId = trimmed.substringAfter('#').substringBefore(')').trim().trim('\'', '"')
            return if (refId.isNotEmpty()) PaintSpec.UrlRef(refId) else PaintSpec.None
        }
        val parsed = parseSvgColor(trimmed)
        return if (parsed != null) PaintSpec.Solid(parsed) else PaintSpec.Inherit
    }

    private fun parseSvgColor(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        val low = s.lowercase(Locale.ROOT)
        if (low == "none" || low == "transparent") return Color.TRANSPARENT

        // #RGB short hex
        if (low.startsWith("#") && low.length == 4) {
            val r = low[1]
            val g = low[2]
            val b = low[3]
            return runCatching { Color.parseColor("#$r$r$g$g$b$b") }.getOrNull()
        }
        // rgb(r, g, b) or rgba(r, g, b, a)
        if (low.startsWith("rgb(") || low.startsWith("rgba(")) {
            val inner = low.substringAfter('(').substringBefore(')')
            val parts = inner.split(',').map { it.trim() }
            if (parts.size >= 3) {
                val r = parts[0].toFloatOrNull()?.toInt()?.coerceIn(0, 255) ?: 0
                val g = parts[1].toFloatOrNull()?.toInt()?.coerceIn(0, 255) ?: 0
                val b = parts[2].toFloatOrNull()?.toInt()?.coerceIn(0, 255) ?: 0
                val a = if (parts.size >= 4) ((parts[3].toFloatOrNull() ?: 1f) * 255f).toInt().coerceIn(0, 255) else 255
                return Color.argb(a, r, g, b)
            }
        }
        return runCatching { Color.parseColor(s) }.getOrNull() ?: namedColors[low]
    }

    private fun parseTransform(raw: String?): Matrix? {
        if (raw.isNullOrBlank()) return null
        val matrix = Matrix()
        val regex = Regex("""(translate|scale|rotate|matrix)\s*\(([^)]*)\)""")
        var matched = false
        for (m in regex.findAll(raw)) {
            val op = m.groupValues[1].lowercase(Locale.ROOT)
            val nums = parseFloatList(m.groupValues[2])
            matched = true
            when (op) {
                "translate" -> {
                    val tx = nums.getOrElse(0) { 0f }
                    val ty = nums.getOrElse(1) { 0f }
                    matrix.preTranslate(tx, ty)
                }
                "scale" -> {
                    val sx = nums.getOrElse(0) { 1f }
                    val sy = nums.getOrElse(1) { sx }
                    matrix.preScale(sx, sy)
                }
                "rotate" -> {
                    val deg = nums.getOrElse(0) { 0f }
                    if (nums.size >= 3) {
                        matrix.preRotate(deg, nums[1], nums[2])
                    } else {
                        matrix.preRotate(deg)
                    }
                }
                "matrix" -> {
                    if (nums.size >= 6) {
                        val cm = Matrix()
                        cm.setValues(
                            floatArrayOf(
                                nums[0], nums[2], nums[4],
                                nums[1], nums[3], nums[5],
                                0f, 0f, 1f
                            )
                        )
                        matrix.preConcat(cm)
                    }
                }
            }
        }
        return if (matched) matrix else null
    }

    private fun parsePercentOrFloat(raw: String?, fallback: Float): Float {
        if (raw.isNullOrBlank()) return fallback
        val s = raw.trim()
        return if (s.endsWith("%")) {
            (s.dropLast(1).trim().toFloatOrNull() ?: (fallback * 100f)) / 100f
        } else {
            s.toFloatOrNull() ?: fallback
        }
    }

    private fun parseDimension(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
            .removeSuffix("px")
            .removeSuffix("dp")
            .removeSuffix("pt")
            .trim()
        return cleaned.toFloatOrNull()
    }

    private fun parseFloatList(raw: String?): List<Float> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.trim()
            .split(Regex("""[\s,]+"""))
            .mapNotNull { it.trim().toFloatOrNull() }
    }

    private fun parsePointPairs(raw: String): List<Pair<Float, Float>> {
        val nums = parseFloatList(raw)
        val pts = ArrayList<Pair<Float, Float>>(nums.size / 2)
        var i = 0
        while (i + 1 < nums.size) {
            pts.add(nums[i] to nums[i + 1])
            i += 2
        }
        return pts
    }

    private fun applyAlpha(color: Int, factor: Float): Int {
        val a = (Color.alpha(color) * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun localTagName(raw: String?): String =
        raw.orEmpty().substringAfter(':').trim().lowercase(Locale.ROOT)

    private fun escapeXmlAttr(s: String): String = s
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private val namedColors = mapOf(
        "white" to Color.WHITE,
        "black" to Color.BLACK,
        "red" to Color.RED,
        "green" to Color.parseColor("#22C55E"),
        "blue" to Color.parseColor("#3B82F6"),
        "yellow" to Color.parseColor("#EAB308"),
        "orange" to Color.parseColor("#F97316"),
        "purple" to Color.parseColor("#A855F7"),
        "pink" to Color.parseColor("#EC4899"),
        "cyan" to Color.parseColor("#06B6D4"),
        "teal" to Color.parseColor("#14B8A6"),
        "indigo" to Color.parseColor("#6366F1"),
        "gray" to Color.parseColor("#64748B"),
        "grey" to Color.parseColor("#64748B"),
        "silver" to Color.parseColor("#CBD5E1"),
        "gold" to Color.parseColor("#FBBF24")
    )
}
