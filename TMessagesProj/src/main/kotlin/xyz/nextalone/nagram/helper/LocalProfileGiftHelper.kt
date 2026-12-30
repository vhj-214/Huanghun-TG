package xyz.nextalone.nagram.helper

import androidx.core.content.edit
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.telegram.messenger.DialogObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.SerializedData
import org.telegram.ui.Stars.StarsController
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.tgnet.TLRPC
import org.telegram.tgnet.tl.TL_stars
import tw.nekomimi.nekogram.NekoConfig
import tw.nekomimi.nekogram.helpers.CloudSettingsHelper
import tw.nekomimi.nekogram.helpers.HuanghunPublicStateHelper
import xyz.nextalone.nagram.NaConfig

data class LocalProfileGiftData(
    var collectibleId: Long,
    var documentId: Long,
    var title: String,
    var slug: String,
    var patternDocumentId: Long,
    var centerColor: Int,
    var edgeColor: Int,
    var patternColor: Int,
    var textColor: Int,
    var localStyle: Boolean = true,
    var senderName: String = "",
    var catalogGiftId: Long = 0L,
    var giftNum: Int = 0,
    // These fields were added after the original compact format. Defaults
    // keep old JSON records readable while allowing the official detail
    // sheet to restore its symbol/model/value rows after process death.
    var modelName: String = "",
    var patternName: String = "",
    var backdropName: String = "",
    var valueAmount: Long = 0L,
    var valueCurrency: String = "",
    var valueUsdAmount: Long = 0L,
    var availabilityIssued: Int = 0,
    var availabilityTotal: Int = 0,
    var originalSenderId: Long = 0L,
    var originalRecipientId: Long = 0L,
    var originalDate: Int = 0,
    var originalMessage: String = "",
    var patternDocumentData: String = "",
    // Full serialized StarGift: recipient reconstructs the exact
    // collectible (backdrop/pattern/model/rarity) instead of an
    // ordinary-looking card rebuilt from compact metadata.
    var giftData: String = ""
)

/**
 * Stores visual-only collectible gifts selected from the "Apply Style" page for the current account.
 * This data never writes Telegram server emoji status, gift pinning, ownership, or payment data.
 */
object LocalProfileGiftHelper {
    const val KEY_PREFIX = "localProfileGift_"
    private const val MOUNTED_AT_PREFIX = "localProfileGiftMountedAt_"

    private val gson = Gson()
    private val listType = object : TypeToken<ArrayList<LocalProfileGiftData>>() {}.type
    private val dataMap = mutableMapOf<Long, ArrayList<LocalProfileGiftData>>()
    private val loadedUsers = mutableSetOf<Long>()
    private val sessionGifts = mutableMapOf<Long, MutableMap<Long, TL_stars.StarGift>>()

    /**
     * Compatibility accessor for callers that only need a single visible collectible.
     */
    @JvmStatic
    fun getMountedGift(user: TLRPC.User?): TLRPC.TL_emojiStatusCollectible? {
        return getMountedGifts(user).firstOrNull()
    }

    /**
     * Returns every locally mounted style collectible for the current local account only.
     */
    @JvmStatic
    fun getMountedGifts(user: TLRPC.User?): ArrayList<TLRPC.TL_emojiStatusCollectible> {
        if (user == null) return arrayListOf()
        if (!isLocalUser(user.id)) {
            // Another Huanghun user: show the collectibles they wear
            // (挂在头像旁) in their published public state. The explicit
            // mounted-id set is authoritative: a gift card that remains
            // on the wall after unwearing (sender-merged copy preserved
            // by the server) must not keep showing around the avatar
            // just because its stale localStyle flag survived.
            val mountedIds = HuanghunPublicStateHelper.mountedGiftIds(user.id)
            val remote = remoteGiftData(user.id)
            val mounted = if (mountedIds != null) {
                remote.filter { it.collectibleId in mountedIds }
            } else {
                remote.filter { it.localStyle }
            }
            return ArrayList(mounted.map(::toStatus))
        }
        return ArrayList(getDataForUser(user.id).filter { it.localStyle }.map(::toStatus))
    }

    /** Published gifts of another Huanghun user, as local gift data. */
    private fun remoteGiftData(userId: Long): ArrayList<LocalProfileGiftData> {
        return ArrayList(HuanghunPublicStateHelper.getCachedGifts(userId).map(::giftToData))
    }

    private fun giftToData(gift: HuanghunPublicStateHelper.Gift): LocalProfileGiftData {
        return LocalProfileGiftData(
            gift.collectibleId,
            gift.documentId,
            gift.title,
            gift.slug,
            gift.patternDocumentId,
            gift.centerColor,
            gift.edgeColor,
            gift.patternColor,
            gift.textColor,
            gift.localStyle,
            gift.senderName,
            gift.catalogGiftId,
            gift.giftNum,
            gift.modelName,
            gift.patternName,
            gift.backdropName,
            gift.valueAmount,
            gift.valueCurrency,
            gift.valueUsdAmount,
            gift.availabilityIssued,
            gift.availabilityTotal,
            gift.originalSenderId,
            gift.originalRecipientId,
            gift.originalDate,
            gift.originalMessage,
            gift.patternDocumentData,
            gift.giftData
        )
    }

    /** Drops the cached copy after a cloud restore rewrote the prefs. */
    @JvmStatic
    fun reloadForUser(userId: Long) {
        if (userId == 0L) return
        loadedUsers.remove(userId)
        dataMap.remove(userId)
        initForUser(userId)
    }

    /**
     * Exposes visual metadata for the local section of the profile gifts page.
     */
    @JvmStatic
    fun getMountedGiftData(user: TLRPC.User?): ArrayList<LocalProfileGiftData> {
        if (user == null) return arrayListOf()
        if (!isLocalUser(user.id)) return remoteGiftData(user.id)
        // Union local + sender-merged published gifts so a received gift
        // shows on own profile immediately after fetch, before any backup.
        // A published copy carrying the exact gift object replaces a
        // stale local compact copy of the same gift, otherwise the old
        // ordinary-looking card hid the chosen model/pattern forever.
        val merged = ArrayList(getDataForUser(user.id))
        remoteGiftData(user.id).forEach { remote ->
            val index = merged.indexOfFirst { it.collectibleId == remote.collectibleId }
            when {
                index < 0 -> merged.add(remote)
                remote.giftData.isNotEmpty() && merged[index].giftData.isEmpty() -> {
                    // Fuller remote copy wins for appearance, but the
                    // local worn flag is authoritative for this account:
                    // replacing it wholesale lost a just-worn gift (or
                    // resurrected a just-unworn one) on publish.
                    val worn = merged[index].localStyle
                    merged[index] = remote
                    merged[index].localStyle = worn
                }
            }
        }
        return merged
    }

    /** Restores a locally stored collectible for visual-only surfaces such as the QR theme picker. */
    @JvmStatic
    fun getLocalStyleGift(currentAccount: Int, userId: Long, data: LocalProfileGiftData): TL_stars.TL_starGiftUnique? {
        if (data.collectibleId == 0L) return null
        val sessionGift = getSessionGift(currentAccount, userId, data)
        val restored = when {
            sessionGift is TL_stars.TL_starGiftUnique -> sessionGift
            deserializeGift(data.giftData) is TL_stars.TL_starGiftUnique ->
                deserializeGift(data.giftData) as TL_stars.TL_starGiftUnique
            else -> TL_stars.TL_starGiftUnique().apply {
                id = data.collectibleId
                gift_id = data.catalogGiftId
                title = data.title
                slug = data.slug
                num = data.giftNum
                sticker = AnimatedEmojiDrawable.findDocument(currentAccount, data.documentId)
                value_amount = data.valueAmount
                value_currency = data.valueCurrency
                value_usd_amount = data.valueUsdAmount
                availability_issued = data.availabilityIssued
                availability_total = data.availabilityTotal
            }
        }

        if (restored.sticker == null && data.catalogGiftId != 0L) {
            val catalog = StarsController.getInstance(currentAccount).getStarGift(data.catalogGiftId)
            if (catalog != null) {
                restored.sticker = catalog.getDocument()
                if (restored.stars == 0L) restored.stars = catalog.stars
                if (restored.availability_issued == 0) restored.availability_issued = catalog.availability_issued
                if (restored.availability_total == 0) restored.availability_total = catalog.availability_total
                if (restored.background == null) restored.background = catalog.background
                if (restored.value_amount == 0L) restored.value_amount = catalog.value_amount
                if (restored.value_currency.isNullOrEmpty()) restored.value_currency = catalog.value_currency
                if (restored.value_usd_amount == 0L) restored.value_usd_amount = catalog.value_usd_amount
            }
        }
        if (restored.value_amount != 0L && !restored.value_currency.isNullOrEmpty()) restored.flags = restored.flags or 256

        restored.attributes.removeAll {
            (it is TL_stars.starGiftAttributeModel && it.document == null) ||
                (it is TL_stars.starGiftAttributePattern && it.document == null)
        }
        if (restored.attributes.none { it is TL_stars.starGiftAttributeBackdrop }) {
            restored.attributes.add(TL_stars.starGiftAttributeBackdrop().apply {
                name = data.backdropName.ifEmpty { data.title }
                center_color = data.centerColor
                edge_color = data.edgeColor
                pattern_color = data.patternColor
                text_color = data.textColor
                rarity = TL_stars.TL_starGiftAttributeRarity()
            })
        }
        if (restored.attributes.none { it is TL_stars.starGiftAttributeModel } && restored.sticker != null) {
            restored.attributes.add(TL_stars.starGiftAttributeModel().apply {
                name = data.modelName.ifEmpty { data.title }
                document = restored.sticker
                rarity = TL_stars.TL_starGiftAttributeRarity()
            })
        }
        if (restored.attributes.none { it is TL_stars.starGiftAttributePattern } && data.patternDocumentId != 0L) {
            val patternDocument = AnimatedEmojiDrawable.findDocument(currentAccount, data.patternDocumentId)
                ?: getPersistedPatternDocument(data)
            if (patternDocument != null) {
                restored.attributes.add(TL_stars.starGiftAttributePattern().apply {
                    name = data.patternName.ifEmpty { data.title }
                    document = patternDocument
                    rarity = TL_stars.TL_starGiftAttributeRarity()
                })
            }
        }
        if (data.originalDate != 0 && data.originalRecipientId != 0L &&
            restored.attributes.none { it is TL_stars.starGiftAttributeOriginalDetails }) {
            restored.attributes.add(TL_stars.starGiftAttributeOriginalDetails().apply {
                if (data.originalSenderId != 0L) {
                    sender_id = TLRPC.TL_peerUser().apply { user_id = data.originalSenderId }
                    flags = flags or 1
                }
                recipient_id = TLRPC.TL_peerUser().apply { user_id = data.originalRecipientId }
                date = data.originalDate
                if (data.originalMessage.isNotEmpty()) {
                    message = TLRPC.TL_textWithEntities().apply {
                        text = data.originalMessage
                        entities = arrayListOf()
                    }
                    flags = flags or 2
                }
            })
        }
        restored.resell_amount = null
        restored.resale_ton_only = false
        if (data.giftNum > 0) restored.num = data.giftNum
        val ownerId = if (userId != 0L) userId
            else UserConfig.getInstance(currentAccount).getClientUserId()
        restored.owner_id = TLRPC.TL_peerUser().apply { user_id = ownerId }
        restored.flags = restored.flags or 1
        restored.owner_name = DialogObject.getShortName(currentAccount, ownerId)
        restored.flags = restored.flags or 2
        return restored
    }

    @JvmStatic
    fun isLocalGift(userId: Long, collectibleId: Long): Boolean {
        return isLocalUser(userId) && collectibleId != 0L && getDataForUser(userId).any { it.collectibleId == collectibleId }
    }

    /**
     * Saves a purchased gift as a local-only profile card for the recipient.
     *
     * Ordinary gifts use a fresh local card ID so repeated purchases of the
     * same catalog item remain visible as separate gifts. Collectibles keep
     * their unique server ID and their original visual backdrop.
     */
    @JvmStatic
    fun addLocalGift(userId: Long, gift: TL_stars.StarGift?, senderName: String = "") {
        if (userId == 0L || gift == null) return
        // Unique gift: compact document id must be the chosen model,
        // not the base catalog sticker, or compact rebuilds show the
        // original gift instead of the sent variant.
        val documentId = gift.attributes
            .filterIsInstance<TL_stars.starGiftAttributeModel>()
            .firstOrNull()?.document?.id ?: gift.getDocument()?.id ?: 0L
        val current = ArrayList(getDataForUser(userId))
        val isCollectible = gift is TL_stars.TL_starGiftUnique
        val cardId = if (isCollectible && gift.id != 0L) {
            gift.id
        } else {
            nextLocalGiftId(current)
        }
        if (cardId == 0L) return

        if (isCollectible) {
            current.removeAll { it.collectibleId == cardId }
        }
        val backdrop = gift.attributes
            .filterIsInstance<TL_stars.starGiftAttributeBackdrop>()
            .firstOrNull()
        val model = gift.attributes
            .filterIsInstance<TL_stars.starGiftAttributeModel>()
            .firstOrNull()
        val pattern = gift.attributes
            .filterIsInstance<TL_stars.starGiftAttributePattern>()
            .firstOrNull()
        val original = gift.attributes
            .filterIsInstance<TL_stars.starGiftAttributeOriginalDetails>()
            .firstOrNull()
        val patternDocumentId = gift.attributes
            .filterIsInstance<TL_stars.starGiftAttributePattern>()
            .firstOrNull()?.document?.id ?: 0L
        val background = gift.background
        // Telegram supplies the official palette on collectible backdrops and on
        // ordinary catalog gifts through StarGift.background.
        val centerColor = backdrop?.center_color ?: background?.center_color ?: DEFAULT_CENTER_COLOR
        val edgeColor = backdrop?.edge_color ?: background?.edge_color ?: DEFAULT_EDGE_COLOR
        val patternColor = backdrop?.pattern_color ?: centerColor
        val textColor = backdrop?.text_color ?: background?.text_color ?: DEFAULT_TEXT_COLOR
        current.add(
            LocalProfileGiftData(
                cardId,
                documentId,
                gift.title ?: if (isCollectible) "典藏礼物" else "普通礼物",
                gift.slug ?: "",
                patternDocumentId,
                centerColor,
                edgeColor,
                patternColor,
                textColor,
                false,
                senderName,
                if (isCollectible) (gift as TL_stars.TL_starGiftUnique).gift_id else gift.id,
                if (isCollectible) gift.num else 0,
                model?.name ?: "",
                pattern?.name ?: "",
                backdrop?.name ?: "",
                gift.value_amount,
                gift.value_currency ?: "",
                gift.value_usd_amount,
                gift.availability_issued,
                gift.availability_total,
                original?.sender_id?.let { DialogObject.getPeerDialogId(it) } ?: 0L,
                original?.recipient_id?.let { DialogObject.getPeerDialogId(it) } ?: 0L,
                original?.date ?: 0,
                original?.message?.text ?: "",
                serializeDocument(pattern?.document),
                serializeGift(gift)
            )
        )
        sessionGifts.getOrPut(userId) { mutableMapOf() }[cardId] = gift
        saveData(userId, current)
        // Immediately publish into recipient public state (other Huanghun
        // client / recipient device pulls on profile/chat open + polling).
        try {
            CloudSettingsHelper.publishGiftImmediately(
                UserConfig.selectedAccount, userId, current.last())
        } catch (_: Throwable) {
        }
    }

    /** Returns the original official gift object while it is available in this session. */
    @JvmStatic
    fun getSessionGift(currentAccount: Int, userId: Long, data: LocalProfileGiftData): TL_stars.StarGift? {
        sessionGifts[userId]?.get(data.collectibleId)?.let { return it }
        // A collectible's catalog id points to the ordinary base gift. Never
        // return that object as the restored gift: doing so changes the saved
        // collectible into a white ordinary card and prevents the unique
        // reconstruction path from restoring its backdrop and details.
        if (isCollectibleData(data)) return null
        return if (data.catalogGiftId != 0L) {
            StarsController.getInstance(currentAccount).getStarGift(data.catalogGiftId)
        } else {
            null
        }
    }

    @JvmStatic
    fun getPersistedPatternDocument(data: LocalProfileGiftData): TLRPC.Document? {
        if (data.patternDocumentData.isEmpty()) return null
        return try {
            val stream = SerializedData(Base64.decode(data.patternDocumentData, Base64.DEFAULT))
            TLRPC.Document.TLdeserialize(stream, stream.readInt32(false), false)
        } catch (_: Exception) {
            null
        }
    }

    /** Broadcasts a local gift mutation through Telegram's established gift-refresh channel. */
    @JvmStatic
    fun notifyProfileGiftChanged(currentAccount: Int, userId: Long) {
        if (userId == 0L) return
        NotificationCenter.getInstance(currentAccount)
            .postNotificationName(NotificationCenter.starUserGiftsLoaded, userId, null)
    }

    @JvmStatic
    fun hasLocalGifts(user: TLRPC.User?): Boolean = user != null &&
        (if (isLocalUser(user.id)) getDataForUser(user.id).isNotEmpty()
        else HuanghunPublicStateHelper.hasCachedGifts(user.id))

    @JvmStatic
    fun isMountedGift(userId: Long, collectibleId: Long): Boolean {
        if (!isLocalUser(userId)) return false
        return getDataForUser(userId).any { it.localStyle && it.collectibleId == collectibleId }
    }

    /** Ids this account currently wears around the avatar (local truth). */
    @JvmStatic
    fun getMountedIds(userId: Long): ArrayList<Long> {
        if (!isLocalUser(userId)) return arrayListOf()
        return ArrayList(getDataForUser(userId).filter { it.localStyle }.map { it.collectibleId })
    }

    @JvmStatic
    fun getMountedChangedAt(userId: Long): Long {
        if (userId == 0L) return 0L
        return NaConfig.getPreferences().getLong(MOUNTED_AT_PREFIX + userId, 0L)
    }

    /**
     * Wearing/unwearing is shared display state, like the emoji status:
     * publish immediately instead of waiting for the 10-minute private
     * backup debounce, which left other Huanghun clients showing the
     * old avatar gifts (or none) long after the owner changed them.
     */
    private fun onMountedChanged(userId: Long) {
        if (userId == 0L || !isLocalUser(userId)) return
        NaConfig.getPreferences().edit {
            putLong(MOUNTED_AT_PREFIX + userId, System.currentTimeMillis())
        }
        try {
            var account = UserConfig.selectedAccount
            for (candidate in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                val config = UserConfig.getInstance(candidate)
                if (config.isClientActivated && config.clientUserId == userId) {
                    account = candidate
                    break
                }
            }
            CloudSettingsHelper.getInstance().publishPublicState(account)
        } catch (_: Throwable) {
        }
    }

    /**
     * Same account on another device wore/unwore a gift: adopt the
     * published mounted set locally so this device's own profile (and
     * its next publish) matches, instead of republishing the stale set.
     * A fetch that started before a newer local change never undoes it.
     */
    @JvmStatic
    fun applyRemoteMountedState(userId: Long, state: HuanghunPublicStateHelper.State) {
        if (userId == 0L || !isLocalUser(userId)) return
        val localChangedAt = getMountedChangedAt(userId)
        if (state.mountedUpdatedAt > 0L && state.mountedUpdatedAt <= localChangedAt) return
        if (state.mountedUpdatedAt == 0L && localChangedAt > 0L) return
        val remote = ArrayList(state.gifts.map(::giftToData))
        val mountedIds: Set<Long> = if (state.hasMountedGiftIds) {
            state.mountedGiftIds.toSet()
        } else {
            remote.filter { it.localStyle }.mapTo(hashSetOf()) { it.collectibleId }
        }
        // Only a strictly newer published set may unwear/delete local
        // gifts. Both timestamps zero means pre-fix data: union the
        // mounted sets instead, or a stale/empty published state would
        // delete gifts worn before this sync existed.
        val authoritative = state.mountedUpdatedAt > localChangedAt
        val current = ArrayList(getDataForUser(userId))
        val remoteIds = remote.mapTo(hashSetOf()) { it.collectibleId }
        for (gift in remote) {
            val index = current.indexOfFirst { it.collectibleId == gift.collectibleId }
            if (index < 0) {
                gift.localStyle = gift.collectibleId in mountedIds
                current.add(gift)
            } else {
                val wasMounted = current[index].localStyle
                if (gift.giftData.isNotEmpty() && current[index].giftData.isEmpty()) {
                    current[index] = gift
                }
                current[index].localStyle = if (authoritative) {
                    gift.collectibleId in mountedIds
                } else {
                    wasMounted || gift.collectibleId in mountedIds
                }
            }
        }
        if (authoritative) {
            // Mounted-only cards unworn on the other device disappear
            // from the published gifts entirely; mirror that instead of
            // keeping them around this device's avatar.
            current.removeAll { it.localStyle && it.collectibleId !in remoteIds && it.collectibleId !in mountedIds }
        }
        saveData(userId, current)
        if (state.mountedUpdatedAt > localChangedAt) {
            NaConfig.getPreferences().edit {
                putLong(MOUNTED_AT_PREFIX + userId, state.mountedUpdatedAt)
            }
        }
    }

    /**
     * Adds one collectible to the locally mounted set without replacing other gifts.
     * A repeated collectible replaces its old metadata instead of creating a duplicate.
     * A null status never clears data.
     */
    @JvmStatic
    fun apply(status: TLRPC.TL_emojiStatusCollectible?, gift: TL_stars.TL_starGiftUnique?) {
        if (status == null) return
        val userId = currentUserId()
        val current = ArrayList(getDataForUser(userId))
        val newData = toData(status, gift)
        current.firstOrNull { it.collectibleId == newData.collectibleId }?.let { previous ->
            if (newData.originalSenderId == 0L) newData.originalSenderId = previous.originalSenderId
            if (newData.originalRecipientId == 0L) newData.originalRecipientId = previous.originalRecipientId
            if (newData.originalDate == 0) newData.originalDate = previous.originalDate
            if (newData.originalMessage.isEmpty()) newData.originalMessage = previous.originalMessage
        }
        // Wearing an owned collectible changes the same gift card into the
        // mounted card. Remove both representations so the gift is never
        // cloned in the gifts section and the persisted state has one owner.
        current.removeAll { it.collectibleId == newData.collectibleId }
        current.add(newData)
        saveData(userId, current)
        onMountedChanged(userId)
    }

    /**
     * Saves all collectible gifts loaded by the profile "Apply Style" page as a local mounted set.
     * Ordinary SavedStarGift cards are intentionally not accepted by this API.
     */
    @JvmStatic
    fun applyAll(gifts: List<TL_stars.TL_starGiftUnique>?) {
        if (gifts.isNullOrEmpty()) return
        val seen = hashSetOf<Long>()
        val mounted = arrayListOf<LocalProfileGiftData>()
        for (gift in gifts) {
            if (!seen.add(gift.id)) continue
            val status = MessagesController.emojiStatusCollectibleFromGift(gift) ?: continue
            mounted.add(toData(status, gift))
        }
        if (mounted.isNotEmpty()) {
            val userId = currentUserId()
            val mountedIds = mounted.mapTo(hashSetOf()) { it.collectibleId }
            val current = ArrayList(getDataForUser(userId).filter { it.collectibleId !in mountedIds })
            current.addAll(mounted)
            saveData(userId, current)
            onMountedChanged(userId)
        }
    }

    @JvmStatic
    fun remove(userId: Long, collectibleId: Long) {
        if (userId == 0L || !isLocalUser(userId)) return
        val current = ArrayList(getDataForUser(userId))
        if (current.removeAll { it.localStyle && it.collectibleId == collectibleId }) {
            saveData(userId, current)
            onMountedChanged(userId)
        }
    }

    /** Removes either an ordinary or a mounted local gift card. */
    @JvmStatic
    fun removeLocalGift(userId: Long, cardId: Long) {
        if (userId == 0L || cardId == 0L || !isLocalUser(userId)) return
        val current = ArrayList(getDataForUser(userId))
        if (current.removeAll { it.collectibleId == cardId }) {
            saveData(userId, current)
            onMountedChanged(userId)
        }
    }

    /** Returns a compact local-only summary for the current account's purchased virtual gifts. */
    @JvmStatic
    fun getCurrentMountedGiftSummary(): String {
        val userId = currentUserId()
        if (userId == 0L) return "当前 0 个"
        val data = getDataForUser(userId)
        if (data.isEmpty()) return "当前 0 个"
        val titles = data.mapNotNull { it.title.takeIf(String::isNotBlank) }.take(3)
        val suffix = if (data.size > titles.size) " 等" else ""
        return "当前 ${data.size} 个：" + titles.joinToString("、") + suffix
    }

    /** Explicit removal is the only operation that clears all local style gifts. */
    @JvmStatic
    fun clear(userId: Long = currentUserId()) {
        if (userId == 0L || !isLocalUser(userId)) return
        dataMap[userId] = arrayListOf()
        sessionGifts.remove(userId)
        loadedUsers.add(userId)
        NaConfig.getPreferences().edit { remove(KEY_PREFIX + userId) }
        onMountedChanged(userId)
    }

    private fun nextLocalGiftId(current: List<LocalProfileGiftData>): Long {
        var candidate = System.currentTimeMillis()
        while (current.any { it.collectibleId == candidate }) {
            candidate++
        }
        return candidate
    }

    private fun applyData(data: ArrayList<LocalProfileGiftData>) {
        val userId = currentUserId()
        if (userId == 0L || data.isEmpty()) return
        saveData(userId, data)
    }

    private fun saveData(userId: Long, data: ArrayList<LocalProfileGiftData>) {
        // Normalize on the way in as well as on load, so a null entry or
        // null string field can never be persisted again.
        val normalized = normalizeGiftList(data)
        dataMap[userId] = normalized
        loadedUsers.add(userId)
        if (normalized.isEmpty()) {
            NaConfig.getPreferences().edit { remove(KEY_PREFIX + userId) }
        } else {
            NaConfig.getPreferences().edit { putString(KEY_PREFIX + userId, gson.toJson(normalized)) }
        }
    }

    /**
     * Gson instantiates [LocalProfileGiftData] reflectively, bypassing the
     * constructor and its defaults: fields missing from old JSON (or stored
     * as explicit JSON null) arrive as null despite their non-null Kotlin
     * types, and a stored array may contain null entries. Drop null
     * entries and restore every string field to "" before any use.
     */
    private fun normalizeGiftList(data: List<LocalProfileGiftData?>?): ArrayList<LocalProfileGiftData> {
        if (data.isNullOrEmpty()) return arrayListOf()
        return ArrayList(data.mapNotNull(::normalizeGiftData))
    }

    private fun normalizeGiftData(data: LocalProfileGiftData?): LocalProfileGiftData? {
        if (data == null) return null
        data.title = normalizeGiftString(data.title)
        data.slug = normalizeGiftString(data.slug)
        data.senderName = normalizeGiftString(data.senderName)
        data.modelName = normalizeGiftString(data.modelName)
        data.patternName = normalizeGiftString(data.patternName)
        data.backdropName = normalizeGiftString(data.backdropName)
        data.valueCurrency = normalizeGiftString(data.valueCurrency)
        data.originalMessage = normalizeGiftString(data.originalMessage)
        data.patternDocumentData = normalizeGiftString(data.patternDocumentData)
        data.giftData = normalizeGiftString(data.giftData)
        return data
    }

    private fun normalizeGiftString(value: String?): String = value ?: ""

    private fun toData(status: TLRPC.TL_emojiStatusCollectible, gift: TL_stars.TL_starGiftUnique?): LocalProfileGiftData {
        return LocalProfileGiftData(
            status.collectible_id,
            status.document_id,
            status.title ?: gift?.title ?: "",
            gift?.slug ?: status.slug ?: "",
            status.pattern_document_id,
            status.center_color,
            status.edge_color,
            status.pattern_color,
            status.text_color,
            true,
            "",
            gift?.gift_id ?: gift?.id ?: 0L,
            gift?.num ?: 0,
            gift?.attributes?.filterIsInstance<TL_stars.starGiftAttributeModel>()?.firstOrNull()?.name ?: "",
            gift?.attributes?.filterIsInstance<TL_stars.starGiftAttributePattern>()?.firstOrNull()?.name ?: "",
            gift?.attributes?.filterIsInstance<TL_stars.starGiftAttributeBackdrop>()?.firstOrNull()?.name ?: "",
            gift?.value_amount ?: 0L,
            gift?.value_currency ?: "",
            gift?.value_usd_amount ?: 0L,
            gift?.availability_issued ?: 0,
            gift?.availability_total ?: 0,
            gift?.attributes?.filterIsInstance<TL_stars.starGiftAttributeOriginalDetails>()?.firstOrNull()?.sender_id?.let { DialogObject.getPeerDialogId(it) } ?: 0L,
            gift?.attributes?.filterIsInstance<TL_stars.starGiftAttributeOriginalDetails>()?.firstOrNull()?.recipient_id?.let { DialogObject.getPeerDialogId(it) } ?: 0L,
            gift?.attributes?.filterIsInstance<TL_stars.starGiftAttributeOriginalDetails>()?.firstOrNull()?.date ?: 0,
            gift?.attributes?.filterIsInstance<TL_stars.starGiftAttributeOriginalDetails>()?.firstOrNull()?.message?.text ?: "",
            serializeDocument(gift?.attributes?.filterIsInstance<TL_stars.starGiftAttributePattern>()?.firstOrNull()?.document),
            serializeGift(gift)
        )
    }

    @JvmStatic
    fun serializeGift(gift: TL_stars.StarGift?): String {
        if (gift == null) return ""
        return try {
            val stream = SerializedData()
            gift.serializeToStream(stream)
            Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    @JvmStatic
    fun deserializeGift(data: String?): TL_stars.StarGift? {
        if (data.isNullOrEmpty()) return null
        return try {
            val stream = SerializedData(Base64.decode(data, Base64.DEFAULT))
            TL_stars.StarGift.TLdeserialize(stream, stream.readInt32(false), false)
        } catch (_: Exception) {
            null
        }
    }

    private fun serializeDocument(document: TLRPC.Document?): String {
        if (document == null) return ""
        return try {
            val stream = SerializedData()
            document.serializeToStream(stream)
            Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    private fun toStatus(data: LocalProfileGiftData): TLRPC.TL_emojiStatusCollectible {
        return TLRPC.TL_emojiStatusCollectible().apply {
            collectible_id = data.collectibleId
            document_id = data.documentId
            title = data.title
            slug = data.slug
            pattern_document_id = data.patternDocumentId
            center_color = data.centerColor
            edge_color = data.edgeColor
            pattern_color = data.patternColor
            text_color = data.textColor
        }
    }

    private fun getDataForUser(userId: Long): ArrayList<LocalProfileGiftData> {
        if (userId == 0L) return arrayListOf()
        initForUser(userId)
        return dataMap[userId] ?: arrayListOf()
    }

    private fun initForUser(userId: Long) {
        if (loadedUsers.contains(userId)) return
        loadedUsers.add(userId)
        val raw = NaConfig.getPreferences().getString(KEY_PREFIX + userId, null)
        dataMap[userId] = try {
            if (raw.isNullOrEmpty()) {
                arrayListOf()
            } else {
                normalizeGiftList(gson.fromJson<ArrayList<LocalProfileGiftData>>(raw, listType))
            }
        } catch (_: Exception) {
            // Migration from the prior single-object format.
            try {
                normalizeGiftList(
                    gson.fromJson(raw, LocalProfileGiftData::class.java)?.let { arrayListOf(it) }
                )
            } catch (_: Exception) {
                arrayListOf()
            }
        }
    }

    private const val DEFAULT_CENTER_COLOR = -11825174
    private const val DEFAULT_EDGE_COLOR = -14195010
    private const val DEFAULT_PATTERN_COLOR = -4597505
    private const val DEFAULT_TEXT_COLOR = -1

    private fun currentUserId(): Long = UserConfig.getInstance(UserConfig.selectedAccount).clientUserId

    private fun isLocalUser(userId: Long): Boolean {
        for (account in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            val config = UserConfig.getInstance(account)
            if (config.isClientActivated && config.clientUserId == userId) return true
        }
        return false
    }

    private fun isCollectibleData(data: LocalProfileGiftData): Boolean {
        // giftNum identifies current persisted collectibles. The other checks
        // keep older preference records compatible with earlier app versions.
        return data.giftNum > 0 || data.localStyle || data.collectibleId == data.catalogGiftId
    }
}
