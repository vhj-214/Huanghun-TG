package org.telegram.ui.Wallet;

/** Compatibility holder for the client's local wallet transaction state. */
public final class WalletEngine2 {
    private WalletEngine2() { }

    public enum SendPhase {
        NONE,
        PREPARING,
        CONFIRMING,
        SENDING,
        COMPLETED,
        FAILED
    }
}
