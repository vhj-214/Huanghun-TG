package org.telegram.ui;

import android.text.TextUtils;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * [NEWS-LOCAL] Huanghun local aggregate feed.
 *
 * The server's feed.getForYou / feed.getFeed are hard-gated on a real Premium
 * account (PREMIUM_ACCOUNT_REQUIRED): neither TL method carries a parameter
 * that could change that, and local Premium is invisible to the server. When
 * local Premium is on and the account is not really Premium (or the server
 * has just refused a feed request with PREMIUM_ACCOUNT_REQUIRED), News is
 * built on the device instead: the newest posts of the broadcast channels
 * the user has joined, merged newest-first. There is no recommendation
 * algorithm and no channel the user has not joined can appear.
 *
 * The news settings still apply: archived channels follow the archive
 * switch, a folder selection limits the channels to those folders (no
 * selection means every joined channel), and channels hidden from
 * "For you" stay out of For you and search. Added keeps hidden channels,
 * as the official Added does.
 */
public final class NewsLocalFeed {

    /** Channels aggregated at most, most recently active first. */
    public static final int MAX_CHANNELS = 150;
    /** Channels searched at most, most recently active first. */
    public static final int MAX_SEARCH_CHANNELS = 60;
    /** Posts fetched per channel and round. */
    public static final int PER_CHANNEL = 5;
    /** Matches fetched per channel for a search. */
    public static final int SEARCH_PER_CHANNEL = 5;
    /** History/search requests in flight at most. */
    public static final int MAX_CONCURRENT = 8;

    private NewsLocalFeed() {
    }

    /** Local Premium is on but the account has no real Premium: the server feed would refuse. */
    public static boolean isLocalPremiumOnly(int account) {
        return NekoConfig.localPremium.Bool() && !UserConfig.getInstance(account).isPremium();
    }

    public static boolean isPremiumRequired(TLRPC.TL_error error) {
        return error != null && "PREMIUM_ACCOUNT_REQUIRED".equalsIgnoreCase(error.text);
    }

    /** One joined broadcast channel that may feed the local aggregate. */
    public static final class Channel {
        public final long dialogId;
        public final TLRPC.Chat chat;
        public final int topMessage;
        public final int lastMessageDate;

        Channel(long dialogId, TLRPC.Chat chat, int topMessage, int lastMessageDate) {
            this.dialogId = dialogId;
            this.chat = chat;
            this.topMessage = topMessage;
            this.lastMessageDate = lastMessageDate;
        }
    }

    /**
     * The channels for one News page (0 For you, 1 Added, 2 search), most
     * recently active first and capped. UI thread: it snapshots the loaded
     * dialogs, so channels whose dialogs have not loaded yet join on a later
     * refresh.
     */
    public static ArrayList<Channel> collectChannels(int account, int page) {
        MessagesController controller = MessagesController.getInstance(account);
        HashSet<Long> hidden = page == 1 ? null : new HashSet<>(NewsSettings.getHiddenChannels(account));
        HashMap<Long, TLRPC.Dialog> dialogs = new HashMap<>();
        collectDialogs(dialogs, controller.getAllDialogs());
        collectDialogs(dialogs, controller.getDialogs(0));
        collectDialogs(dialogs, controller.getDialogs(1));
        ArrayList<Channel> channels = new ArrayList<>();
        for (TLRPC.Dialog dialog : dialogs.values()) {
            if (dialog == null || dialog.id >= 0 || dialog.isFolder) continue;
            TLRPC.Chat chat = controller.getChat(-dialog.id);
            if (!ChatObject.isChannelAndNotMegaGroup(chat)) continue;
            if (chat.left || chat.kicked || chat.deactivated || chat instanceof TLRPC.TL_channelForbidden) continue;
            if (hidden != null && hidden.contains(chat.id)) continue;
            // The archive switch and the folder selection (NewsSettings).
            if (NewsSettings.isExcludedFromAdded(account, dialog.id)) continue;
            channels.add(new Channel(dialog.id, chat, dialog.top_message, dialog.last_message_date));
        }
        Collections.sort(channels, (a, b) -> {
            int byDate = Integer.compare(b.lastMessageDate, a.lastMessageDate);
            return byDate != 0 ? byDate : Long.compare(a.dialogId, b.dialogId);
        });
        int cap = page == 2 ? MAX_SEARCH_CHANNELS : MAX_CHANNELS;
        if (channels.size() > cap) channels.subList(cap, channels.size()).clear();
        return channels;
    }

    private static void collectDialogs(HashMap<Long, TLRPC.Dialog> into, ArrayList<TLRPC.Dialog> dialogs) {
        if (dialogs == null) return;
        for (TLRPC.Dialog dialog : dialogs) {
            if (dialog != null && dialog.id != 0 && !into.containsKey(dialog.id)) into.put(dialog.id, dialog);
        }
    }

    /** A post the feed can show: not a service/empty message, not already expired. */
    public static boolean isPost(TLRPC.Message message) {
        return message != null && message.id > 0 && message.peer_id != null
            && !(message instanceof TLRPC.TL_messageService)
            && !(message instanceof TLRPC.TL_messageEmpty)
            && message.ttl_period == 0;
    }

    /** Newest first; same-second posts by id, then by dialog so the order is stable. */
    public static int compareNewestFirst(TLRPC.Message a, TLRPC.Message b) {
        int byDate = Integer.compare(b.date, a.date);
        if (byDate != 0) return byDate;
        int byId = Integer.compare(b.id, a.id);
        if (byId != 0) return byId;
        long da = a.peer_id != null ? a.peer_id.channel_id : 0;
        long db = b.peer_id != null ? b.peer_id.channel_id : 0;
        return Long.compare(da, db);
    }

    public static void sortNewestFirst(ArrayList<TLRPC.Message> messages) {
        Collections.sort(messages, NewsLocalFeed::compareNewestFirst);
    }

    /** Local search fallback match: the query in the post text/caption or the channel title. */
    public static boolean matchesQuery(TLRPC.Message message, TLRPC.Chat chat, String query) {
        if (message == null || TextUtils.isEmpty(query)) return false;
        String q = query.toLowerCase(Locale.ROOT);
        if (!TextUtils.isEmpty(message.message) && message.message.toLowerCase(Locale.ROOT).contains(q)) return true;
        return chat != null && !TextUtils.isEmpty(chat.title) && chat.title.toLowerCase(Locale.ROOT).contains(q);
    }
}
