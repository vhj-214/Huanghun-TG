package xyz.nextalone.nagram.helper

import org.telegram.messenger.UserConfig
import tw.nekomimi.nekogram.NekoConfig

/**
 * Coordinates Huanghun's local-only virtual Stars balance.
 *
 * The balance is kept per Telegram account (keyed by user id, see
 * [LocalAccountBalance]): switching accounts shows each account's own local
 * Stars, and the old single global value was migrated once to the account
 * that was current at upgrade time. It is used only by the Huanghun
 * purchase-preview flow and never sends a Telegram payment request. Every
 * mutation emits Telegram's existing balance-update notification so all
 * attached balance views redraw immediately.
 */
object LocalStarsHelper {

    /** Balance of the currently selected account. Prefer the account overload. */
    @JvmStatic
    fun getBalance(): Long = getBalance(UserConfig.selectedAccount)

    @JvmStatic
    fun getBalance(currentAccount: Int): Long = LocalAccountBalance.getBalance(
        currentAccount,
        NekoConfig.huanghunLocalStars,
        NekoConfig.huanghunLocalStarsInitialized
    )

    @JvmStatic
    fun canAfford(amount: Long): Boolean = canAfford(UserConfig.selectedAccount, amount)

    @JvmStatic
    fun canAfford(currentAccount: Int, amount: Long): Boolean =
        amount >= 0L && getBalance(currentAccount) >= amount

    /**
     * Atomically validates and spends local virtual Stars for the supplied UI
     * account. Returns false without changing the balance when it is too low.
     */
    @JvmStatic
    fun spend(currentAccount: Int, amount: Long): Boolean = LocalAccountBalance.spend(
        currentAccount,
        amount,
        NekoConfig.huanghunLocalStars,
        NekoConfig.huanghunLocalStarsInitialized
    )

    @JvmStatic
    fun setBalance(currentAccount: Int, amount: Long) {
        LocalAccountBalance.setBalance(
            currentAccount,
            amount,
            NekoConfig.huanghunLocalStars,
            NekoConfig.huanghunLocalStarsInitialized
        )
    }
}
