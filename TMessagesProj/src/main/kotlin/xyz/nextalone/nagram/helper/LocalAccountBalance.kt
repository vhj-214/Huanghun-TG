package xyz.nextalone.nagram.helper

import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.UserConfig
import tw.nekomimi.nekogram.NekoConfig
import tw.nekomimi.nekogram.config.ConfigItem

/**
 * Per-account storage for Huanghun's local-only virtual balances (Stars / Gram).
 *
 * Each Telegram account owns an independent balance keyed by its user id
 * ("<legacyKey>_uid_<uid>") in the same "nkmrcfg" preferences file that held
 * the old single global value, so switching accounts shows each account's own
 * balance and spending on one account never touches another.
 *
 * Migration: the old global value is claimed exactly once, by the currently
 * selected account on its first balance access after the upgrade, and is then
 * removed. It is never copied to other accounts; an account seen for the
 * first time without a legacy value to inherit starts from [DEFAULT_BALANCE],
 * the same seed a fresh install always had, so the local purchase-preview
 * feature stays available on every account. A balance that was spent down to
 * zero stays zero: the presence of the per-uid key, not its value, marks an
 * account as already seeded.
 *
 * Access from a non-selected account never consumes the pending legacy value,
 * so a background account cannot claim the balance that belongs to the
 * account the user is actually looking at.
 */
internal object LocalAccountBalance {

    const val DEFAULT_BALANCE = 9_999_999L

    private const val MIGRATED_SUFFIX = "_migrated_v1"
    private const val UID_INFIX = "_uid_"

    private val lock = Any()

    fun getBalance(
        currentAccount: Int,
        legacyValue: ConfigItem,
        legacyInitialized: ConfigItem
    ): Long {
        synchronized(lock) {
            val uid = uidOf(currentAccount)
            if (uid == 0L) return 0L
            val prefs = NekoConfig.getPreferences()
            val key = legacyValue.key + UID_INFIX + uid
            if (prefs.contains(key)) {
                return prefs.getLong(key, 0L).coerceAtLeast(0L)
            }
            val migratedKey = legacyValue.key + MIGRATED_SUFFIX
            val claimLegacy = currentAccount == UserConfig.selectedAccount &&
                !prefs.getBoolean(migratedKey, false)
            val initial = if (claimLegacy) {
                // Read the legacy value straight from preferences rather than
                // the in-memory ConfigItem, so migration is correct regardless
                // of config load order. Old behaviour seeded the default on
                // first use unless a real balance (including an intentionally
                // spent-down zero, marked by the initialized flag) existed;
                // an absent key meant the ConfigItem default.
                val legacy = if (prefs.contains(legacyValue.key)) {
                    prefs.getLong(legacyValue.key, DEFAULT_BALANCE)
                } else {
                    DEFAULT_BALANCE
                }
                val initialized = prefs.getBoolean(legacyInitialized.key, false)
                if (!initialized && legacy <= 0L) DEFAULT_BALANCE
                else legacy.coerceAtLeast(0L)
            } else {
                DEFAULT_BALANCE
            }
            val editor = prefs.edit().putLong(key, initial)
            if (claimLegacy) {
                editor.putBoolean(migratedKey, true)
                editor.remove(legacyValue.key)
                editor.remove(legacyInitialized.key)
            }
            // Commit synchronously: if the process dies before an async apply
            // flushes, the legacy value could be claimed a second time by a
            // different account.
            editor.commit()
            return initial
        }
    }

    fun setBalance(
        currentAccount: Int,
        amount: Long,
        legacyValue: ConfigItem,
        legacyInitialized: ConfigItem
    ) {
        synchronized(lock) {
            val uid = uidOf(currentAccount)
            if (uid != 0L) {
                val prefs = NekoConfig.getPreferences()
                val editor = prefs.edit()
                    .putLong(legacyValue.key + UID_INFIX + uid, amount.coerceAtLeast(0L))
                // An explicit set from the selected account supersedes the
                // pending legacy value; consume it so it cannot resurface on
                // another account later.
                val migratedKey = legacyValue.key + MIGRATED_SUFFIX
                if (currentAccount == UserConfig.selectedAccount &&
                    !prefs.getBoolean(migratedKey, false)
                ) {
                    editor.putBoolean(migratedKey, true)
                    editor.remove(legacyValue.key)
                    editor.remove(legacyInitialized.key)
                }
                editor.commit()
            }
        }
        NotificationCenter.getInstance(currentAccount)
            .postNotificationName(NotificationCenter.starBalanceUpdated)
    }

    fun spend(
        currentAccount: Int,
        amount: Long,
        legacyValue: ConfigItem,
        legacyInitialized: ConfigItem
    ): Boolean {
        if (amount < 0L) return false
        synchronized(lock) {
            val balance = getBalance(currentAccount, legacyValue, legacyInitialized)
            if (balance < amount) return false
            // Reentrant on the same lock; posts the balance-update notification.
            setBalance(currentAccount, balance - amount, legacyValue, legacyInitialized)
            return true
        }
    }

    private fun uidOf(currentAccount: Int): Long {
        if (!UserConfig.isAccountIndexValid(currentAccount)) return 0L
        return UserConfig.getInstance(currentAccount).getClientUserId()
    }
}
