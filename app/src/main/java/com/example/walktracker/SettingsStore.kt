package com.example.walktracker



import android.content.Context

/** Saved user settings. */
object StrideSettings {
    private const val PREFS = "walk_settings"
    private const val KEY = "stride_cm"

    fun get(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 70)

    fun set(ctx: Context, cm: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, cm).apply()
    }
}

object WeightSettings {
    private const val PREFS = "walk_settings"
    private const val KEY = "weight_kg"

    fun get(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 75)

    fun set(ctx: Context, kg: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, kg).apply()
    }
}