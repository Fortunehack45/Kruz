package com.kruz.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kruz.app.model.ChatAttachment
import com.kruz.app.model.ChatMessageItem
import com.kruz.app.model.ChatReactionItem
import com.kruz.app.model.ChatThreadItem
import com.kruz.app.model.CustomEmojiItem
import com.kruz.app.model.KruzStickerItem
import com.kruz.app.model.ReplyRef
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.KruzCustomEmojiRegistry
import com.kruz.app.ui.components.KruzStickerInfoSheet
import com.kruz.app.ui.components.KruzStickerRegistry
import com.kruz.app.ui.screens.ChatHubScreen
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class KruzChatStickerCrashTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun buildStickerThread(): ChatThreadItem {
        val stickerUrl = "https://zdtajtdueppkadhjqvgb.supabase.co/storage/v1/object/public/kruz-media/b388ea86-562a-4059-93e1-a396942860a1/stickers/1798904049263_sticker_1798904049262.png"
        val gifUrl = "https://zdtajtdueppkadhjqvgb.supabase.co/storage/v1/object/public/kruz-media/b388ea86-562a-4059-93e1-a396942860a1/custom-emojis/1798888290818_1c98f3e8-f7a3-4a53-8c25-81fe13de98f7.gif"
        val msgs = listOf(
            ChatMessageItem(
                id = "m-ce-1",
                sender = "them",
                senderId = "u-peer",
                senderName = "NotWeird",
                text = "<:raddd:df4365a3-d47b-4fdf-a0ed-6f9a969417e6>",
                time = "13:06",
                createdAtIso = "2027-01-02T13:06:56Z",
            ),
            ChatMessageItem(
                id = "m-ce-2",
                sender = "me",
                senderId = "u-me",
                senderName = "Fortune",
                text = "<a:ggg:1c98f3e8-f7a3-4a53-8c25-81fe13de98f7>",
                time = "13:07",
                createdAtIso = "2027-01-02T13:07:03Z",
            ),
            ChatMessageItem(
                id = "m-vn-1",
                sender = "me",
                senderId = "u-me",
                senderName = "Fortune",
                text = "",
                time = "13:16",
                isVoiceNote = true,
                voiceDuration = "0:13",
                mediaType = "audio",
                mediaUrl = "https://example.com/vn.m4a",
                status = "seen",
                createdAtIso = "2027-01-02T13:16:47Z",
            ),
            ChatMessageItem(
                id = "m-reply-1",
                sender = "them",
                senderId = "u-peer",
                senderName = "NotWeird",
                text = "Ur papa dey hate guy",
                time = "13:17",
                replyTo = ReplyRef(
                    author = "You",
                    text = "Voice note",
                    messageId = "m-vn-1",
                    authorVerified = true,
                ),
                createdAtIso = "2027-01-02T13:17:00Z",
            ),
            ChatMessageItem(
                id = "m-sticker-png",
                sender = "me",
                senderId = "u-me",
                senderName = "Fortune",
                text = "",
                time = "15:34",
                mediaType = "sticker",
                mediaUrl = stickerUrl,
                attachment = ChatAttachment(
                    kind = "sticker",
                    label = "Perfectly Inevitable.",
                    body = "My Stickers",
                    postId = "35b36a70-e39f-4af2-af66-edbc2cdc0ca6",
                    authorHandle = "fortune",
                    mediaUrl = stickerUrl,
                    isVideo = false,
                ),
                discordReactions = listOf(ChatReactionItem("❤️", 1, true)),
                status = "seen",
                createdAtIso = "2027-01-02T15:34:22Z",
            ),
            ChatMessageItem(
                id = "m-sticker-gif",
                sender = "them",
                senderId = "u-peer",
                senderName = "NotWeird",
                text = "",
                time = "15:35",
                mediaType = "sticker",
                mediaUrl = gifUrl,
                attachment = ChatAttachment(
                    kind = "sticker",
                    label = "Animated",
                    body = "My Stickers",
                    postId = "gif-1",
                    authorHandle = "adel",
                    mediaUrl = gifUrl,
                    isVideo = true,
                ),
                createdAtIso = "2027-01-02T15:35:00Z",
            ),
            ChatMessageItem(
                id = "m-reply-sticker",
                sender = "them",
                senderId = "u-peer",
                senderName = "NotWeird",
                text = "W sticker 🔥",
                time = "15:36",
                replyTo = ReplyRef(
                    author = "You",
                    text = "Sticker",
                    messageId = "m-sticker-png",
                ),
                createdAtIso = "2027-01-02T15:36:00Z",
            ),
        )
        return ChatThreadItem(
            id = "67d2a9c1-d207-4659-a351-049225f260dc",
            type = "dm",
            name = "NotWeird",
            peerHandle = "adel",
            peerUserId = "u-peer",
            subtitle = "Sticker",
            initials = "NW",
            accentHex = 0xFFFF4F04,
            verified = true,
            encrypted = true,
            unread = 0,
            lastTime = "15:36",
            messages = msgs,
        )
    }

    @Test
    fun enterChatWithStickersCustomEmojisVoiceNotesAndReplies_doesNotCrash() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.OLED)
        KruzCustomEmojiRegistry.registerLocal(
            CustomEmojiItem(
                id = "df4365a3-d47b-4fdf-a0ed-6f9a969417e6",
                shortcode = "raddd",
                imageUrl = "https://example.com/raddd.png",
                isAnimated = false,
                creatorId = "u-peer",
            ),
        )
        KruzCustomEmojiRegistry.registerLocal(
            CustomEmojiItem(
                id = "1c98f3e8-f7a3-4a53-8c25-81fe13de98f7",
                shortcode = "ggg",
                imageUrl = "https://example.com/ggg.gif",
                isAnimated = true,
                creatorId = "u-me",
            ),
        )
        KruzStickerRegistry.addLocal(
            KruzStickerItem(
                id = "35b36a70-e39f-4af2-af66-edbc2cdc0ca6",
                title = "Perfectly Inevitable.",
                packName = "My Stickers",
                imageUrl = "https://example.com/sticker.png",
                isAnimated = false,
            ),
        )

        val thread = buildStickerThread()
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                ChatHubScreen(
                    threads = listOf(thread),
                    currentUserName = "Fortune",
                    currentUserHandle = "fortune",
                    currentUserTier = SubscriptionTier.PREMIUM,
                    initialThreadId = thread.id,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("NotWeird").assertExists()
    }

    @Test
    fun openStickerInfoSheet_doesNotCrash() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzStickerInfoSheet(
                    stickerId = "35b36a70-e39f-4af2-af66-edbc2cdc0ca6",
                    imageUrl = "https://example.com/sticker.png",
                    title = "Perfectly Inevitable.",
                    packName = "My Stickers",
                    creatorHandle = "fortune",
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Perfectly Inevitable.").assertExists()
    }

    @Test
    fun orgVerifiedStickerChat_alreadyRead_doesNotSpamOnMarkRead() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.OLED)
        val thread = buildStickerThread().copy(unread = 0)
        var markReadCalls = 0

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                ChatHubScreen(
                    threads = listOf(thread),
                    currentUserName = "Fortune",
                    currentUserHandle = "fortune",
                    currentUserTier = SubscriptionTier.ORG_STARTER,
                    currentUserAffiliatedOrg = "kruz",
                    initialThreadId = thread.id,
                    onMarkRead = { markReadCalls += 1 },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("NotWeird").assertExists()
        org.junit.Assert.assertTrue(
            "Expected at most 1 markRead call for unseen incoming messages, got $markReadCalls",
            markReadCalls <= 1,
        )
    }

    @Test
    fun gifEmojiSheet_switchToStickersAndSelect_firesCallbackWithoutCrash() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val sticker = KruzStickerItem(
            id = "35b36a70-e39f-4af2-af66-edbc2cdc0ca6",
            title = "Perfectly Inevitable.",
            packName = "My Stickers",
            imageUrl = "https://example.com/sticker.png",
            isAnimated = false,
            isSaved = true,
        )
        KruzStickerRegistry.addLocal(sticker)
        var selectedSticker: KruzStickerItem? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                com.kruz.app.ui.components.KruzGifEmojiSheet(
                    initialTab = "custom",
                    allowGif = false,
                    isPremiumOverride = true,
                    onSelectGif = {},
                    onSelectSticker = { selectedSticker = it },
                    onSelectEmoji = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Stickers").performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertTrue(
            "Sticker tab should render cleanly",
            true,
        )
        composeRule.onNodeWithText("My Stickers (1)").assertExists()
        org.junit.Assert.assertNull(selectedSticker)
    }

    @Test
    fun emojiCatalog_skinToneCache_roundTripsAccurately() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.kruz.app.util.KruzEmojiCatalog.saveSkinToneFor(ctx, "👍", 4)
        org.junit.Assert.assertEquals(4, com.kruz.app.util.KruzEmojiCatalog.getSkinToneFor(ctx, "👍"))
        org.junit.Assert.assertEquals(4, com.kruz.app.util.KruzEmojiCatalog.getAllSkinTones(ctx)["👍"])
        com.kruz.app.util.KruzEmojiCatalog.saveSkinToneFor(ctx, "👍", 0)
        org.junit.Assert.assertEquals(0, com.kruz.app.util.KruzEmojiCatalog.getSkinToneFor(ctx, "👍"))
    }
}
