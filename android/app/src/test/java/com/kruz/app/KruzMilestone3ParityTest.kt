package com.kruz.app

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import com.google.firebase.messaging.RemoteMessage
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.KruzTab
import com.kruz.app.model.NotificationItem
import com.kruz.app.model.NotificationPrefs
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.model.VibePeerItem
import com.kruz.app.push.KruzCallCapsuleBus
import com.kruz.app.push.KruzCallCapsuleEvent
import com.kruz.app.push.KruzFirebaseMessagingService
import com.kruz.app.push.KruzIncomingCallService
import com.kruz.app.push.KruzLiveCapsuleHelper
import com.kruz.app.push.KruzNotificationActionReceiver
import com.kruz.app.push.KruzNotificationHelper
import com.kruz.app.ui.components.KruzLayoutInfo
import com.kruz.app.ui.components.KruzNavigationRail
import com.kruz.app.ui.components.KruzPermanentNavigationRail
import com.kruz.app.ui.components.KruzPosture
import com.kruz.app.ui.components.KruzTabletopSplitLayout
import com.kruz.app.ui.components.KruzTwoPaneLayout
import com.kruz.app.ui.components.KruzWidthClass
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.computeKruzLayoutInfo
import com.kruz.app.ui.screens.KruzActiveCallOverlay
import com.kruz.app.ui.screens.KruzCallParticipant
import com.kruz.app.ui.screens.KruzCallRecord
import com.kruz.app.ui.screens.KruzCallsHubScreen
import com.kruz.app.ui.screens.MutualFriendItem
import com.kruz.app.ui.screens.NotificationsScreen
import com.kruz.app.ui.screens.OnboardingAuthScreen
import com.kruz.app.ui.screens.PremiumScreen
import com.kruz.app.ui.screens.VibeMatchScreen
import com.kruz.app.ui.screens.parseVibeMatchResponse
import com.kruz.app.ui.screens.shouldApplyVibeMatchAttempt
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1024dp-h768dp-xhdpi")
class KruzMilestone3ParityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        KruzNotificationHelper.clearDedupCacheForTest()
    }

    private fun fakeFoldingFeature(
        bounds: Rect,
        orientation: FoldingFeature.Orientation,
        state: FoldingFeature.State = FoldingFeature.State.HALF_OPENED,
        occlusion: FoldingFeature.OcclusionType = FoldingFeature.OcclusionType.FULL,
        separating: Boolean = true,
    ): FoldingFeature = object : FoldingFeature {
        override val bounds: Rect = bounds
        override val isSeparating: Boolean = separating
        override val occlusionType: FoldingFeature.OcclusionType = occlusion
        override val orientation: FoldingFeature.Orientation = orientation
        override val state: FoldingFeature.State = state
    }

    @Test
    fun computeKruzLayoutInfo_resolvesCompactMediumExpandedBookAndTabletop() {
        val density = Density(2f)

        val compact = computeKruzLayoutInfo(390.dp, null, density)
        assertEquals(KruzWidthClass.COMPACT, compact.widthClass)
        assertFalse(compact.isTabletOrWide)
        assertEquals(KruzPosture.NORMAL, compact.posture)
        assertFalse(compact.hasHinge)

        val medium = computeKruzLayoutInfo(700.dp, null, density)
        assertEquals(KruzWidthClass.MEDIUM, medium.widthClass)
        assertTrue(medium.isTabletOrWide)
        assertEquals(KruzPosture.NORMAL, medium.posture)

        val expanded = computeKruzLayoutInfo(1024.dp, null, density)
        assertEquals(KruzWidthClass.EXPANDED, expanded.widthClass)
        assertTrue(expanded.isTabletOrWide)

        // Surface Duo Book posture (vertical hinge 780..828px -> 390dp..414dp at density 2)
        val bookFeature = fakeFoldingFeature(
            bounds = Rect(780, 0, 828, 1800),
            orientation = FoldingFeature.Orientation.VERTICAL,
        )
        val book = computeKruzLayoutInfo(804.dp, WindowLayoutInfo(listOf(bookFeature)), density)
        assertEquals(KruzPosture.BOOK, book.posture)
        assertTrue(book.hasHinge)
        assertEquals(390.dp, book.pane1WidthDp)
        assertEquals(390.dp, book.pane2WidthDp)

        // Tabletop posture (horizontal hinge 760..800px -> 380dp..400dp at density 2)
        val tabletopFeature = fakeFoldingFeature(
            bounds = Rect(0, 760, 1800, 800),
            orientation = FoldingFeature.Orientation.HORIZONTAL,
        )
        val tabletop = computeKruzLayoutInfo(760.dp, WindowLayoutInfo(listOf(tabletopFeature)), density)
        assertEquals(KruzPosture.TABLETOP, tabletop.posture)
        assertTrue(tabletop.hasHinge)
        assertEquals(380.dp, tabletop.hingeBoundsDp?.top)
        assertEquals(400.dp, tabletop.hingeBoundsDp?.bottom)
    }

    @Test
    fun adaptiveTwoPaneAndTabletopLayouts_neverRenderUnderHingeGap() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val bookInfo = KruzLayoutInfo(
            widthClass = KruzWidthClass.MEDIUM,
            isTabletOrWide = true,
            hasHinge = true,
            posture = KruzPosture.BOOK,
            hingeBoundsDp = DpRect(380.dp, 0.dp, 412.dp, 768.dp),
            pane1WidthDp = 380.dp,
            pane2WidthDp = 380.dp,
        )

        val tabletopInfo = KruzLayoutInfo(
            widthClass = KruzWidthClass.MEDIUM,
            isTabletOrWide = true,
            hasHinge = true,
            posture = KruzPosture.TABLETOP,
            hingeBoundsDp = DpRect(0.dp, 360.dp, 768.dp, 384.dp),
        )
        var showTabletop by mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides palette,
                LocalKruzLayoutInfo provides if (showTabletop) tabletopInfo else bookInfo,
            ) {
                if (!showTabletop) {
                    Box(modifier = Modifier.width(792.dp).fillMaxSize()) {
                        KruzTwoPaneLayout(
                            pane1 = { Box(Modifier.fillMaxSize().testTag("pane1_box")) { Text("Pane 1") } },
                            pane2 = { Box(Modifier.fillMaxSize().testTag("pane2_box")) { Text("Pane 2") } },
                        )
                    }
                } else {
                    KruzTabletopSplitLayout(
                        topPane = { Box(Modifier.fillMaxSize().testTag("top_stage")) { Text("Top Stage") } },
                        bottomPane = { Box(Modifier.fillMaxSize().testTag("bottom_controls")) { Text("Bottom Controls") } },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val p1Bounds = composeRule.onNodeWithTag("pane1_box").getUnclippedBoundsInRoot()
        val hingeBounds = composeRule.onNodeWithTag("kruz_hinge_gap").getUnclippedBoundsInRoot()
        val p2Bounds = composeRule.onNodeWithTag("pane2_box").getUnclippedBoundsInRoot()
        assertTrue("Pane 1 must stop before hinge left", p1Bounds.right <= hingeBounds.left + 0.5.dp)
        assertTrue("Pane 2 must start after hinge right", p2Bounds.left >= hingeBounds.right - 0.5.dp)
        assertTrue("Hinge gap must preserve 32dp physical separation", (hingeBounds.right - hingeBounds.left) >= 31.dp)

        // Now verify Tabletop split layout
        showTabletop = true
        composeRule.waitForIdle()
        val topBounds = composeRule.onNodeWithTag("top_stage").getUnclippedBoundsInRoot()
        val hGapBounds = composeRule.onNodeWithTag("kruz_tabletop_hinge_gap").getUnclippedBoundsInRoot()
        val bottomBounds = composeRule.onNodeWithTag("bottom_controls").getUnclippedBoundsInRoot()
        assertTrue("Top stage must end above hinge", topBounds.bottom <= hGapBounds.top + 0.5.dp)
        assertTrue("Bottom controls must start below hinge", bottomBounds.top >= hGapBounds.bottom - 0.5.dp)
    }

    @Test
    fun adaptiveChromeAndScreens_renderRailsTwoPaneSplitAndMultiColGrids() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val expandedInfo = KruzLayoutInfo(widthClass = KruzWidthClass.EXPANDED, isTabletOrWide = true)
        val mediumInfo = KruzLayoutInfo(widthClass = KruzWidthClass.MEDIUM, isTabletOrWide = true)
        var step by mutableStateOf(0)

        composeRule.setContent {
            val activeInfo = if (step == 1) mediumInfo else expandedInfo
            CompositionLocalProvider(
                LocalKruzPalette provides palette,
                LocalKruzLayoutInfo provides activeInfo,
            ) {
                when (step) {
                    0 -> KruzPermanentNavigationRail(
                        activeTab = KruzTab.PULSE,
                        activeSheet = null,
                        showProfile = false,
                        showCallsHub = false,
                        showSearch = false,
                        unreadMessages = 4,
                        unreadNotifs = 2,
                        bookmarkedCount = 3,
                        campus = "UNILAG",
                        walletBalanceLabel = "₦12,500",
                        userName = "Adaeze Okafor",
                        selfHandle = "ada_creates",
                        subscriptionTier = SubscriptionTier.PREMIUM,
                        isSquareAvatar = false,
                        userAvatarRes = null,
                        userAvatarUrl = null,
                        themeMode = KruzThemeMode.DARK,
                        onSelectTab = {},
                        onCompose = {},
                        onOpenSearch = {},
                        onOpenNotifications = {},
                        onOpenCalls = {},
                        onOpenWallet = {},
                        onOpenCreatorStudio = {},
                        onOpenBookmarks = {},
                        onOpenPremium = {},
                        onOpenSpaces = {},
                        onOpenProfile = {},
                        onOpenCampusPicker = {},
                        onOpenSettings = {},
                        onCycleTheme = {},
                        onOpenAccountSwitcher = {},
                    )
                    1 -> KruzNavigationRail(
                        activeTab = KruzTab.SQUADS,
                        unreadMessages = 2,
                        unreadNotifs = 1,
                        userAvatarRes = null,
                        userAvatarUrl = null,
                        userInitials = "AO",
                        isSquareAvatar = false,
                        onSelectTab = {},
                        onCompose = {},
                        onOpenNotifications = {},
                        onOpenCalls = {},
                        onOpenWallet = {},
                        onOpenDrawer = {},
                    )
                    2 -> OnboardingAuthScreen(initialStage = "welcome", onComplete = { _, _, _, _, _, _, _ -> })
                    else -> PremiumScreen(currentTier = SubscriptionTier.FREE, onSelectTier = {}, onClose = {}, onToast = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("kruz_perm_rail").assertIsDisplayed()
        composeRule.onNodeWithText("Home").assertIsDisplayed()
        composeRule.onNodeWithText("Creator Studio").assertIsDisplayed()
        composeRule.onNodeWithText("UNILAG").assertIsDisplayed()
        composeRule.onNodeWithText("₦12,500").assertIsDisplayed()

        // Medium navigation rail
        step = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("kruz_nav_rail").assertIsDisplayed()

        // Expanded Onboarding split hero + card
        step = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Join the conversation").assertIsDisplayed()
        composeRule.onNodeWithText("Get Started").assertIsDisplayed()

        // Expanded Premium multi-column grid
        step = 3
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Free").assertIsDisplayed()
        composeRule.onNodeWithText("Premium").assertIsDisplayed()
        composeRule.onNodeWithText("Premium Pro").assertIsDisplayed()
    }

    @Test
    fun liveCapsuleHelper_andCallCapsuleBus_buildStartUpdateMuteHangupAndUpload() = runBlocking {
        KruzLiveCapsuleHelper.ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(nm)
        val channel = nm.getNotificationChannel(KruzLiveCapsuleHelper.CHANNEL_ONGOING_LIVE)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel!!.importance)
        assertNull("Ongoing live channel must be silent so updates never re-alert", channel.sound)

        val callId = "call-live-1"
        val callNotif = KruzLiveCapsuleHelper.buildOngoingCallNotification(
            context = context,
            callId = callId,
            displayName = "Adaeze Okafor",
            isVideo = true,
            isMuted = false,
            startedAtMs = System.currentTimeMillis() - 12_000L,
        )
        assertEquals(NotificationCompat.CATEGORY_CALL, callNotif.category)
        assertTrue((callNotif.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertTrue(callNotif.extras.getBoolean(KruzLiveCapsuleHelper.EXTRA_REQUEST_PROMOTED_ONGOING, false))
        assertEquals("LIVE", callNotif.extras.getString(KruzLiveCapsuleHelper.EXTRA_SHORT_CRITICAL_TEXT))

        // Start & update call capsule
        KruzLiveCapsuleHelper.startOrUpdateOngoingCall(
            context = context,
            callId = callId,
            displayName = "Adaeze Okafor",
            isVideo = true,
            isMuted = false,
            startedAtMs = System.currentTimeMillis(),
        )
        val notifId = KruzLiveCapsuleHelper.ongoingCallNotifId(callId)
        assertNotNull(shadowNm.getNotification(notifId))

        // Muted update keeps notification active and changes critical text
        KruzLiveCapsuleHelper.startOrUpdateOngoingCall(
            context = context,
            callId = callId,
            displayName = "Adaeze Okafor",
            isVideo = true,
            isMuted = true,
            startedAtMs = System.currentTimeMillis(),
        )
        assertEquals(
            "MUTED",
            shadowNm.getNotification(notifId).extras.getString(KruzLiveCapsuleHelper.EXTRA_SHORT_CRITICAL_TEXT),
        )

        // Receiver ACTION_CALL_MUTE_TOGGLE emits on KruzCallCapsuleBus without cancelling capsule
        val receiver = KruzNotificationActionReceiver()
        val muteEventDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(3_000L) { KruzCallCapsuleBus.events.first() }
        }
        receiver.onReceive(
            context,
            Intent(context, KruzNotificationActionReceiver::class.java).apply {
                action = KruzLiveCapsuleHelper.ACTION_CALL_MUTE_TOGGLE
                putExtra(KruzNotificationHelper.EXTRA_CALL_ID, callId)
                putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
            },
        )
        val muteEv = muteEventDeferred.await()
        assertTrue(muteEv is KruzCallCapsuleEvent.ToggleMute && muteEv.callId == callId)
        assertNotNull("ToggleMute must not cancel ongoing call capsule", shadowNm.getNotification(notifId))

        // Receiver ACTION_CALL_HANGUP cancels ongoing capsule and emits EndCall
        val endEventDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(3_000L) { KruzCallCapsuleBus.events.first() }
        }
        receiver.onReceive(
            context,
            Intent(context, KruzNotificationActionReceiver::class.java).apply {
                action = KruzLiveCapsuleHelper.ACTION_CALL_HANGUP
                putExtra(KruzNotificationHelper.EXTRA_CALL_ID, callId)
                putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
            },
        )
        val endEv = endEventDeferred.await()
        assertTrue(endEv is KruzCallCapsuleEvent.EndCall && endEv.callId == callId)
        assertNull("Hangup must cancel ongoing call capsule", shadowNm.getNotification(notifId))

        // Stop idempotency
        KruzLiveCapsuleHelper.stopOngoingCall(context, callId)
        assertNull(shadowNm.getNotification(notifId))

        // Upload progress capsule 0..100% -> finishUpload dismisses
        val uploadId = "up-reel-1"
        KruzLiveCapsuleHelper.updateUploadProgress(context, uploadId, "Uploading reel...", 42)
        val upNotif = shadowNm.getNotification(KruzLiveCapsuleHelper.uploadNotifId(uploadId))
        assertNotNull(upNotif)
        assertEquals(NotificationCompat.CATEGORY_PROGRESS, upNotif.category)
        assertEquals("42%", upNotif.extras.getString(KruzLiveCapsuleHelper.EXTRA_SHORT_CRITICAL_TEXT))
        KruzLiveCapsuleHelper.finishUpload(context, uploadId)
        assertNull(shadowNm.getNotification(KruzLiveCapsuleHelper.uploadNotifId(uploadId)))

        // Notification.Builder metadata bridge for KruzMediaPlaybackService
        val nb = Notification.Builder(context, KruzLiveCapsuleHelper.CHANNEL_ONGOING_LIVE)
        KruzLiveCapsuleHelper.applyLiveCapsuleMetadata(nb, shortCriticalText = "LIVE", progressPct = null)
        val builtMedia = nb.build()
        assertTrue(builtMedia.extras.getBoolean(KruzLiveCapsuleHelper.EXTRA_REQUEST_PROMOTED_ONGOING, false))
        assertEquals("LIVE", builtMedia.extras.getString(KruzLiveCapsuleHelper.EXTRA_SHORT_CRITICAL_TEXT))
    }

    @Test
    fun transactionPushNotifications_prefsChannelsActionsFilterAndDeepLinks() {
        val txKinds = listOf("transfer", "withdrawal", "tip", "subscribe", "market_trade", "kz_reward")
        val allEnabled = NotificationPrefs()
        val walletDisabled = NotificationPrefs(walletMonetization = false)

        for (kind in txKinds) {
            assertTrue("$kind must be allowed when walletMonetization=true", allEnabled.allowsKind(kind))
            assertFalse("$kind must be blocked when walletMonetization=false", walletDisabled.allowsKind(kind))
            assertEquals(KruzNotificationHelper.CHANNEL_ACCOUNT, KruzNotificationHelper.channelForKind(kind))
        }

        // Build rich notifications for each transaction kind
        for (kind in listOf("transfer", "withdrawal", "tip", "subscribe", "kz_reward")) {
            val n = KruzNotificationHelper.buildRichNotification(
                context = context,
                data = mapOf(
                    "notification_id" to "tx-$kind",
                    "kind" to kind,
                    "title" to "Wallet update ($kind)",
                    "body" to "₦5,000 settled cleanly.",
                ),
            )
            assertEquals(1, n.actions.size)
            assertEquals("View Wallet", n.actions[0].title.toString())
        }

        val tradeNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "tx-trade",
                "kind" to "market_trade",
                "post_id" to "post-mkt-1",
                "title" to "Post Market trade",
                "body" to "Royalty credited.",
            ),
        )
        assertEquals("View Post", tradeNotif.actions[0].title.toString())

        // NotificationsScreen Wallet filter includes withdrawal & kz_reward
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val items = listOf(
            NotificationItem(
                id = "n-wd",
                type = "withdrawal",
                category = "wallet",
                actorName = "Kruz Cash",
                actorHandle = "kruz",
                actorInitials = "KC",
                accentHex = 0xFF10B981,
                title = "Withdrawal completed",
                body = "₦10,000 sent to your bank.",
                timeAgo = "1m",
            ),
            NotificationItem(
                id = "n-kz",
                type = "kz_reward",
                category = "wallet",
                actorName = "Kruz Points",
                actorHandle = "kruz",
                actorInitials = "KZ",
                accentHex = 0xFFFF5A36,
                title = "Daily KZ streak claimed",
                body = "+35 KZ added to your wallet.",
                timeAgo = "2m",
            ),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                NotificationsScreen(
                    notifications = items,
                    onMarkAllRead = {},
                    onSelectNotification = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("notif_filter_row").performScrollToNode(hasText("Wallet"))
        composeRule.onNodeWithText("Wallet").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Withdrawal completed", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Daily KZ streak claimed", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("₦10,000 sent to your bank.").assertIsDisplayed()
        composeRule.onNodeWithText("+35 KZ added to your wallet.").assertIsDisplayed()

        // MainActivity.resolveLaunchUri routes kz_reward -> wallet?section=kz, withdrawal -> wallet
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val resolveMethod = MainActivity::class.java.getDeclaredMethod("resolveLaunchUri", Intent::class.java).apply {
            isAccessible = true
        }
        fun resolve(intent: Intent?): Uri? = resolveMethod.invoke(activity, intent) as? Uri

        assertEquals(
            "kruz://shortcut/wallet?section=kz",
            resolve(Intent().putExtra(KruzNotificationHelper.EXTRA_NOTIF_KIND, "kz_reward"))?.toString(),
        )
        assertEquals(
            "kruz://shortcut/wallet",
            resolve(Intent().putExtra(KruzNotificationHelper.EXTRA_NOTIF_KIND, "withdrawal"))?.toString(),
        )
        assertEquals(
            "kruz://post/post-mkt-1",
            resolve(
                Intent()
                    .putExtra(KruzNotificationHelper.EXTRA_NOTIF_KIND, "market_trade")
                    .putExtra(KruzNotificationHelper.EXTRA_TARGET_POST_ID, "post-mkt-1"),
            )?.toString(),
        )
    }

    @Test
    fun vibeMatchAndCalls_handleEmptyMatchedTabletopAndParticipantExclusion() {
        // Null/empty responses never crash
        val emptyResp = parseVibeMatchResponse(null)
        assertFalse(emptyResp.matched)
        assertNull(emptyResp.peer)

        val queuedResp = parseVibeMatchResponse(JSONObject().put("matched", false).put("queued", true))
        assertFalse(queuedResp.matched)
        assertTrue(queuedResp.queued)

        val matchedResp = parseVibeMatchResponse(
            JSONObject()
                .put("matched", true)
                .put("session_id", "11111111-2222-3333-4444-555555555555")
                .put(
                    "peer",
                    JSONObject()
                        .put("id", "u-peer-1")
                        .put("display_name", "Amaka")
                        .put("handle", "amaka_ng")
                        .put("campus", "UNILAG")
                        .put("account_tier", "premium"),
                ),
        )
        assertTrue(matchedResp.matched)
        assertEquals("vibe:11111111222233334444555555555555", matchedResp.roomKey)
        assertEquals("Amaka", matchedResp.peer?.name)
        assertTrue(matchedResp.peer?.verified == true)

        val call = KruzCallRecord(
            id = "call-invite-check",
            hostId = "u1",
            callType = "voice",
            mode = "direct",
            title = "Study Sync",
            status = "active",
            inviteCode = "STD-1234",
            scheduledFor = null,
            myStatus = "joined",
            participants = listOf(
                KruzCallParticipant("u1", "You", "you", null, "host", "joined"),
                KruzCallParticipant("f1", "Adaeze", "ada", null, "participant", "joined"),
            ),
        )
        val friends = listOf(
            MutualFriendItem("f1", "Adaeze", "ada", null, "UNILAG"),
            MutualFriendItem("f2", "Tobi", "tobi", null, "OAU"),
        )
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        var screenStep by mutableStateOf(0)
        composeRule.setContent {
            val layout = if (screenStep == 2) {
                KruzLayoutInfo(widthClass = KruzWidthClass.EXPANDED, isTabletOrWide = true)
            } else {
                KruzLayoutInfo(widthClass = KruzWidthClass.COMPACT)
            }
            CompositionLocalProvider(
                LocalKruzPalette provides palette,
                LocalKruzLayoutInfo provides layout,
            ) {
                when (screenStep) {
                    0 -> VibeMatchScreen(campus = "UNILAG", peers = emptyList(), initialPhase = "connected")
                    1 -> KruzActiveCallOverlay(
                        call = call,
                        friends = friends,
                        onInviteFriend = {},
                        onEndOrLeave = {},
                        onToast = {},
                    )
                    else -> KruzCallsHubScreen(
                        calls = listOf(call.copy(status = "scheduled")),
                        friends = friends,
                        onRefresh = {},
                        onStartCall = { _, _, _, _ -> },
                        onJoinByCode = {},
                        onRejoinCall = {},
                        onCancelCall = {},
                        onBack = {},
                        onToast = {},
                        currentUserId = "u1",
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Waiting for a live match").assertIsDisplayed()

        // ActiveCallOverlay excludes already-joined friends from mid-call invite sheet
        screenStep = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithText("STD-1234").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add friend").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Add friends to call").assertIsDisplayed()
        composeRule.onNodeWithText("Tobi (@tobi)").assertIsDisplayed()
        assertTrue(
            "Already-joined friend Adaeze must be excluded from mid-call invite sheet",
            composeRule.onAllNodesWithText("Adaeze (@ada)").fetchSemanticsNodes().isEmpty(),
        )

        // Silent call-dismiss push stops KruzIncomingCallService without posting notification
        val fcmService = Robolectric.setupService(KruzFirebaseMessagingService::class.java)
        val dismissMsg = RemoteMessage.Builder("sender@gcm.googleapis.com")
            .setData(
                mapOf(
                    "kind" to "call",
                    "call_id" to "call-dismiss-1",
                    "status" to "ended",
                    "silent" to "true",
                ),
            )
            .build()
        fcmService.onMessageReceived(dismissMsg)
        assertNull(KruzIncomingCallService.activeCallId)

        // KruzCallsHubScreen two-pane on EXPANDED
        screenStep = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Calls").assertIsDisplayed()
        composeRule.onNodeWithText("Start Now").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @Test
    fun gateRepairs_blankCallIdCancel_uploadProgressLifecycle_andNarrowTwoPaneClamp() = runBlocking {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(nm)

        // 1. Blank callId normalizes to "active_call" in BOTH startOrUpdateOngoingCall and stopOngoingCall
        KruzLiveCapsuleHelper.startOrUpdateOngoingCall(
            context = context,
            callId = "",
            displayName = "Blank Call",
            isVideo = false,
            isMuted = false,
            startedAtMs = System.currentTimeMillis(),
        )
        val normalizedId = KruzLiveCapsuleHelper.ongoingCallNotifId("active_call")
        assertNotNull("Blank callId must post under active_call ID", shadowNm.getNotification(normalizedId))
        KruzLiveCapsuleHelper.stopOngoingCall(context, callId = "")
        assertNull("stopOngoingCall with blank callId must cancel active_call ID", shadowNm.getNotification(normalizedId))

        // 2. Upload progress lifecycle: failed/cancelled uploads always dismiss via finally without dangling notifications
        KruzLiveCapsuleHelper.updateUploadProgress(context, "up-fail-1", "Uploading reel...", 55)
        val upId = KruzLiveCapsuleHelper.uploadNotifId("up-fail-1")
        assertNotNull(shadowNm.getNotification(upId))
        KruzLiveCapsuleHelper.finishUpload(context, "up-fail-1", title = "Upload failed", success = false)
        assertNull("Failed upload must cancel upload capsule immediately", shadowNm.getNotification(upId))

        // Calling production KruzSupabaseClient.uploadMedia with context always cleans up upload capsule in finally
        val res = KruzSupabaseClient.uploadMedia(
            folder = "voice-notes",
            fileName = "vn.m4a",
            bytes = byteArrayOf(1, 2, 3),
            contentType = "audio/mp4",
            context = context,
            uploadLabel = "Sending voice note...",
        )
        assertNull(res)
        assertTrue(
            "uploadMedia must leave zero active upload progress notifications after failure",
            shadowNm.allNotifications.none { it.category == NotificationCompat.CATEGORY_PROGRESS },
        )

        // 3. Narrow (< 290dp) KruzTwoPaneLayout clamps pane1Width cleanly so pane2 never collapses to 0dp
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides palette,
                LocalKruzLayoutInfo provides KruzLayoutInfo(widthClass = KruzWidthClass.COMPACT),
            ) {
                Box(modifier = Modifier.width(240.dp).fillMaxSize()) {
                    KruzTwoPaneLayout(
                        pane1 = { Box(Modifier.fillMaxSize().testTag("narrow_pane1")) { Text("P1") } },
                        pane2 = { Box(Modifier.fillMaxSize().testTag("narrow_pane2")) { Text("P2") } },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val p1 = composeRule.onNodeWithTag("narrow_pane1").getUnclippedBoundsInRoot()
        val p2 = composeRule.onNodeWithTag("narrow_pane2").getUnclippedBoundsInRoot()
        val p1W = p1.right - p1.left
        val p2W = p2.right - p2.left
        assertTrue("Pane 1 must clamp <= 45% of 240dp (was $p1W)", p1W <= 112.dp)
        assertTrue("Pane 2 must keep positive width on narrow containers (was $p2W)", p2W >= 120.dp)
    }

    @Test
    fun gateRepairs_vibeMatchLiveCapsuleBusAndCancelRaceAttemptSafety() {
        // 1. Monotonic attempt ID blocks stale joinVibeQueue completions after Cancel / Next
        assertTrue(shouldApplyVibeMatchAttempt(capturedAttemptId = 3, currentAttemptId = 3))
        assertFalse(shouldApplyVibeMatchAttempt(capturedAttemptId = 3, currentAttemptId = 4))

        // 2. Active VibeMatch session starts Live Capsule, responds to KruzCallCapsuleBus ToggleMute & EndCall
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(nm)
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val peer = VibePeerItem(
            id = "peer-vibe-1",
            name = "Zainab Musa",
            handle = "zainab_m",
            campus = "ABU",
            course = "Law",
            level = "300L",
            initials = "ZM",
            accentHex = 0xFF2E323B,
            interest = "Music",
            icebreaker = "Best afrobeats album?",
        )
        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides palette,
                LocalKruzLayoutInfo provides KruzLayoutInfo(widthClass = KruzWidthClass.COMPACT),
            ) {
                VibeMatchScreen(campus = "ABU", peers = listOf(peer), initialPhase = "connected")
            }
        }
        composeRule.waitForIdle()
        val expectedNotifId = KruzLiveCapsuleHelper.ongoingCallNotifId("vibe_${peer.id}")
        val activeNotif = shadowNm.getNotification(expectedNotifId)
        assertNotNull("Connected VibeMatch must start Live Capsule", activeNotif)
        assertEquals("LIVE", activeNotif.extras.getString(KruzLiveCapsuleHelper.EXTRA_SHORT_CRITICAL_TEXT))

        // Bus ToggleMute updates capsule to MUTED
        KruzCallCapsuleBus.emitToggleMute("vibe_${peer.id}")
        composeRule.waitForIdle()
        val mutedNotif = shadowNm.getNotification(expectedNotifId)
        assertNotNull(mutedNotif)
        assertEquals("MUTED", mutedNotif.extras.getString(KruzLiveCapsuleHelper.EXTRA_SHORT_CRITICAL_TEXT))

        // Bus EndCall ends session back to lobby and cancels capsule
        KruzCallCapsuleBus.emitEndCall("vibe_${peer.id}")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Start video match").assertIsDisplayed()
        assertNull("Ending VibeMatch via bus must cancel Live Capsule", shadowNm.getNotification(expectedNotifId))
    }
}
