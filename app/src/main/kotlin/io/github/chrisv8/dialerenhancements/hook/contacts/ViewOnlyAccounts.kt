// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Chris (chris-v8)
// Origin: written for DialerEnhancements (2026-11-28). The rule follows Android's public contacts
// sync-adapter documentation (ContactsAccountType / EditSchema); no Google code is copied.

package io.github.chrisv8.dialerenhancements.hook.contacts

import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.ContactsContract
import io.github.chrisv8.dialerenhancements.hook.HookLog
import io.github.chrisv8.dialerenhancements.hook.HookSettings
import io.github.chrisv8.dialerenhancements.shared.Contract.FeatureIds
import org.xmlpull.v1.XmlPullParser

/**
 * Account types of "view-only" contacts from connected apps (Signal, WhatsApp, Telegram, …):
 * apps that add their users to the phone's contacts but don't let anyone edit them there.
 *
 * An app's contacts are view-only when its contacts sync adapter can't send changes back
 * (`supportsUploading="false"`), or when it describes its contacts for the contacts apps
 * without an `EditSchema` (the part that says how to edit them). Apps that don't describe
 * their contacts at all, Google and Exchange accounts and the phone's own storage count as
 * normal. Nothing is hard-coded by app name.
 */
internal object ViewOnlyAccounts {
    private const val SYNC_ADAPTER = "android.content.SyncAdapter"

    /** Meta-data names under which an app describes its contacts; the first one found wins. */
    private val STRUCTURE_KEYS = listOf("android.provider.ALTERNATE_CONTACTS_STRUCTURE", "android.provider.CONTACTS_STRUCTURE")
    private const val EDIT_SCHEMA = "EditSchema"

    /** Apps can be installed or removed while Google Phone runs, so the answer is renewed now and then. */
    private const val MAX_AGE_MS = 60_000L

    @Volatile
    private var cached: Pair<Long, Set<String>>? = null

    /** The view-only account types while the "hide view-only contacts" setting is on, else none. */
    fun hiddenTypes(context: Context): Set<String> =
        if (HookSettings.hideViewOnlyContacts) types(context) else emptySet()

    fun types(context: Context): Set<String> {
        val now = SystemClock.elapsedRealtime()
        cached?.let { (at, types) -> if (now - at < MAX_AGE_MS) return types }
        val types = try {
            load(context)
        } catch (t: Throwable) {
            // Hide nothing rather than hide the wrong contacts.
            HookLog.error(FeatureIds.CONTACT_FILTERS, "can't tell which contacts are view-only", t)
            emptySet()
        }
        cached = now to types
        return types
    }

    private fun load(context: Context): Set<String> {
        val pm = context.packageManager
        val packages = AccountManager.get(context).authenticatorTypes.associate { it.type to it.packageName }
        return ContentResolver.getSyncAdapterTypes()
            .filter { it.authority == ContactsContract.AUTHORITY && it.accountType !in AccountKey.DEVICE_ACCOUNT_TYPES }
            .filter { adapter ->
                !adapter.supportsUploading() ||
                    packages[adapter.accountType]?.let { describesEditing(pm, it) } == false
            }
            .mapTo(HashSet()) { it.accountType }
            .also { types -> HookLog.debug(FeatureIds.CONTACT_FILTERS) { "view-only account types: ${types.sorted()}" } }
    }

    /** Whether [packageName]'s contacts description has an edit part; null when it has no description. */
    private fun describesEditing(pm: PackageManager, packageName: String): Boolean? {
        val services = pm.queryIntentServices(Intent(SYNC_ADAPTER).setPackage(packageName), PackageManager.GET_META_DATA)
        for (service in services) {
            val info = service.serviceInfo ?: continue
            for (key in STRUCTURE_KEYS) {
                val parser = info.loadXmlMetaData(pm, key) ?: continue
                parser.use {
                    while (true) {
                        when (it.next()) {
                            XmlPullParser.END_DOCUMENT -> return false
                            XmlPullParser.START_TAG -> if (it.name == EDIT_SCHEMA) return true
                        }
                    }
                }
            }
        }
        return null
    }
}
