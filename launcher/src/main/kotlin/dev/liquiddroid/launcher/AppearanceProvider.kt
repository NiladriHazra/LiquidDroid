package dev.liquiddroid.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.os.UserHandle

internal const val FOLLOW_STYLE = "dev.liquiddroid.FOLLOW_HOME_STYLE"

// ContentProvider.call does not enforce a read permission. Use Android's verified attribution,
// then require a unique, ordinary app identity. Never derive the identity from method arguments.
internal fun singleCaller(
    name: String?, packages: Array<String>?, sameUser: Boolean, uid: Int, applicationUid: Int,
    sharedUserId: String?
) = sameUser && !name.isNullOrBlank() && packages?.singleOrNull() == name &&
    applicationUid == uid && sharedUserId == null

class AppearanceProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(authority: String, method: String, arg: String?, extras: Bundle?): Bundle? {
        if (authority != "dev.liquiddroid.launcher.appearance" || method != "isGlassEnabled" ||
            arg != null || extras != null) return null

        val ctx = context ?: return null
        val pm = ctx.packageManager
        return try {
            val uid = Binder.getCallingUidOrThrow()
            val sameUser = UserHandle.getUserHandleForUid(uid) == Process.myUserHandle()
            if (!sameUser || uid == Process.myUid()) return null
            val name = callingPackage ?: return null
            val pkg = pm.getPackageInfo(name, PackageManager.GET_META_DATA)
            val app = pkg.applicationInfo ?: return null
            if (pkg.packageName != name || !singleCaller(
                    name, pm.getPackagesForUid(uid), sameUser, uid, app.uid, pkg.sharedUserId
                ) || !app.enabled || app.metaData?.getBoolean(FOLLOW_STYLE) != true) return null

            val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(name)
            val visible = pm.queryIntentActivities(launch, 0).any { result ->
                val entry = result.activityInfo ?: return@any false
                entry.packageName == name && entry.applicationInfo.uid == uid && entry.exported &&
                    entry.enabled && (entry.permission == null ||
                    ctx.checkSelfPermission(entry.permission) == PackageManager.PERMISSION_GRANTED)
            }
            if (!visible || pkg.firstInstallTime <= 0) return null
            val style = ctx.homePreferences().readStyling()
            val enabled = style.full || installationKey(name, pkg.firstInstallTime) in style.selected
            Bundle(1).apply { putBoolean("enabled", enabled) }
        } catch (_: PackageManager.NameNotFoundException) {
            null // Package removed between attribution and lookup.
        } catch (_: RuntimeException) {
            null // Invalid attribution, locked storage or unavailable package service.
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
}
