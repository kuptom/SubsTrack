package com.substrack.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.util.Log

/**
 * Debug-only bootstrap hook (DEBUG VARIANT ONLY — lives in app/src/debug, so it is
 * compiled and registered for debug builds exclusively; release builds never see it).
 *
 * ContentProviders are installed by the system right after Application.onCreate(),
 * which gives us a compile-safe "app start" hook without touching any main-source
 * code or enabling BuildConfig globally. On first launch after install it seeds a
 * realistic demo subscription portfolio for presentation screenshots, then sets a
 * SharedPreferences flag so it never runs again.
 */
class DemoSeedProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val ctx: Context = context ?: return false
        try {
            DemoDataSeeder.seedIfNotSeeded(ctx.applicationContext)
        } catch (e: Exception) {
            // Never crash app startup over demo data.
            Log.e(TAG, "Demo seeding hook failed", e)
        }
        return true
    }

    // ContentProvider API surface — all stubs; this provider is never queried.
    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?
    ): Int = 0

    private companion object {
        const val TAG = "DemoSeedProvider"
    }
}