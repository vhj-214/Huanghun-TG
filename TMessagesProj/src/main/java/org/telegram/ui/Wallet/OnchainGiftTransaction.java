package org.telegram.ui.Wallet;

import org.telegram.tgnet.tl.TL_wallet;

/** Minimal wallet helper retained for transaction address formatting. */
public final class OnchainGiftTransaction {
    private OnchainGiftTransaction() { }

    public static String counterpartyOf(TL_wallet.WalletOnchainGiftAction action) {
        if (action instanceof TL_wallet.walletOnchainGiftActionOfferCreate) return ((TL_wallet.walletOnchainGiftActionOfferCreate) action).counterparty_address;
        if (action instanceof TL_wallet.walletOnchainGiftActionOfferAccept) return ((TL_wallet.walletOnchainGiftActionOfferAccept) action).counterparty_address;
        if (action instanceof TL_wallet.walletOnchainGiftActionOfferCancel) return ((TL_wallet.walletOnchainGiftActionOfferCancel) action).counterparty_address;
        if (action instanceof TL_wallet.walletOnchainGiftActionOfferDecline) return ((TL_wallet.walletOnchainGiftActionOfferDecline) action).counterparty_address;
        if (action instanceof TL_wallet.walletOnchainGiftActionOfferExpire) return ((TL_wallet.walletOnchainGiftActionOfferExpire) action).counterparty_address;
        return null;
    }
}
