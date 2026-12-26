package xyz.nextalone.nagram.helper

import org.telegram.messenger.UserConfig
import tw.nekomimi.nekogram.NekoConfig

/**
 * Local-only Gram balance used by the gift preview/purchase flow.
 *
 * Kept per Telegram account (keyed by user id, see [LocalAccountBalance]):
 * switching accounts shows each account's own local Gram, and the old single
 * global value was migrated once to the account that was current at upgrade
 * time. It never sends a Telegram payment request or changes server-side TON
 * balance.
 */
object LocalGramHelper {

    /** Balance of the currently selected account. Prefer the account overload. */
    @JvmStatic
    fun getBalance(): Long = getBalance(UserConfig.selectedAccount)

    @JvmStatic
    fun getBalance(currentAccount: Int): Long = LocalAccountBalance.getBalance(
        currentAccount,
        NekoConfig.huanghunLocalGram,
        NekoConfig.huanghunLocalGramInitialized
    )

    @JvmStatic
    fun canAfford(amount: Long): Boolean = canAfford(UserConfig.selectedAccount, amount)

    @JvmStatic
    fun canAfford(currentAccount: Int, amount: Long): Boolean =
        amount >= 0L && getBalance(currentAccount) >= amount

    /**
     * Atomically validates and spends local Gram for the supplied UI account.
     * Returns false without changing the balance when it is too low.
     */
    @JvmStatic
    fun spend(currentAccount: Int, amount: Long): Boolean = LocalAccountBalance.spend(
        currentAccount,
        amount,
        NekoConfig.huanghunLocalGram,
        NekoConfig.huanghunLocalGramInitialized
    )

    @JvmStatic
    fun setBalance(currentAccount: Int, amount: Long) {
        LocalAccountBalance.setBalance(
            currentAccount,
            amount,
            NekoConfig.huanghunLocalGram,
            NekoConfig.huanghunLocalGramInitialized
        )
    }
}
