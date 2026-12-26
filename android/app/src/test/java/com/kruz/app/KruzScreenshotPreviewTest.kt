package com.kruz.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.kruz.app.ui.theme.KruzThemeMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class KruzScreenshotPreviewTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outputDir = File("build/outputs/android_previews").apply { mkdirs() }

    private fun captureScreen(
        fileName: String,
        route: String,
        expectedText: String? = null,
        themeMode: KruzThemeMode = KruzThemeMode.DARK,
        previewData: com.kruz.app.model.KruzPreviewData? = TestFixtures.samplePreviewData(),
    ) {
        val bg = if (themeMode == KruzThemeMode.LIGHT) Color.WHITE else Color.BLACK
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.setBackgroundColor(bg)
        }
        composeRule.setContent {
            KruzAppRoot(initialPreviewRoute = route, initialThemeMode = themeMode, previewData = previewData)
        }
        composeRule.waitForIdle()
        if (expectedText != null) {
            val matches = composeRule.onAllNodesWithText(expectedText, substring = true).fetchSemanticsNodes()
            assert(matches.isNotEmpty()) { "Expected text '$expectedText' not found on route '$route'" }
        }
        composeRule.runOnUiThread {
            val view = composeRule.activity.window.decorView
            val w = view.width.coerceAtLeast(780)
            val h = view.height.coerceAtLeast(1688)
            val widthSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            view.measure(widthSpec, heightSpec)
            view.layout(0, 0, w, h)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(bg)
            view.draw(canvas)
            FileOutputStream(File(outputDir, fileName)).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
        }
    }

    @Test fun capture_01_pulse() = captureScreen("android_01_pulse.png", "pulse", "kruz")
    @Test fun capture_02_x_thread() = captureScreen("android_02_x_thread.png", "x_thread", "Reply to @")
    @Test fun capture_03_squads() = captureScreen("android_03_squads.png", "squads", "k/tech-ng")
    @Test fun capture_04_reddit_thread() = captureScreen("android_04_reddit_thread.png", "reddit_thread", "k/confessions")
    @Test fun capture_05_vibe() = captureScreen("android_05_vibe.png", "vibe", "VibeMatch")
    @Test fun capture_06_reels() = captureScreen("android_06_reels.png", "reels", "ada_creates")
    @Test fun capture_07_tiktok_comments() = captureScreen("android_07_tiktok_comments.png", "tiktok_comments", "comments")
    @Test fun capture_08_chat() = captureScreen("android_08_chat.png", "chat", "Messages")
    @Test fun capture_09_profile() = captureScreen("android_09_profile.png", "profile", "Tobi Adeyemi")
    @Test fun capture_10_drawer() = captureScreen("android_10_drawer.png", "drawer", "Live Spaces")
    @Test fun capture_11_compose_post() = captureScreen("android_11_compose_post.png", "compose_post", "Add to thread")
    @Test fun capture_12_compose_reel() = captureScreen("android_12_compose_reel.png", "compose_reel", "Original audio")
    @Test fun capture_13_settings() = captureScreen("android_13_settings.png", "settings", "Your account")
    @Test fun capture_14_edit_profile() = captureScreen("android_14_edit_profile.png", "edit_profile", "Edit profile")
    @Test fun capture_15_notifications() = captureScreen("android_15_notifications.png", "notifications", "Notifications")
    @Test fun capture_16_space() = captureScreen("android_16_space.png", "space", "UNILAG Night Cruise")
    @Test fun capture_17_chat_room() = captureScreen("android_17_chat_room.png", "chat_room", "Adaeze Okafor")
    @Test fun capture_18_premium() = captureScreen("android_18_premium.png", "premium", "Premium Pro")
    @Test fun capture_19_premium_org() = captureScreen("android_19_premium_org.png", "premium_org", "Starter Org")
    @Test fun capture_20_creator_studio() = captureScreen("android_20_creator_studio.png", "creator_studio", "28-day reach")
    @Test fun capture_21_post_market() = captureScreen("android_21_post_market.png", "post_market", "MORE")
    @Test fun capture_22_wallet() = captureScreen("android_22_wallet.png", "wallet", "Non-cash")
    @Test fun capture_23_analytics() = captureScreen("android_23_analytics.png", "analytics", "Impressions")
    @Test fun capture_24_post_market_sheet() = captureScreen("android_24_post_market_sheet.png", "post_market_sheet", "Activity")
    @Test fun capture_25_compose_quote() = captureScreen("android_25_compose_quote.png", "compose_quote", "Add a comment")
    @Test fun capture_26_bookmarks() = captureScreen("android_26_bookmarks.png", "bookmarks", "Bookmarks")
    @Test fun capture_27_chat_light() = captureScreen("android_27_chat_light.png", "chat", "Messages", KruzThemeMode.LIGHT)
    @Test fun capture_28_post_market_light() = captureScreen("android_28_post_market_light.png", "post_market_sheet", "Activity", KruzThemeMode.LIGHT)
    @Test fun capture_29_verified_sheet() = captureScreen("android_29_verified_sheet.png", "verified_sheet", "Verified account")
    @Test fun capture_30_compose_light() = captureScreen("android_30_compose_light.png", "compose_post", "Post", KruzThemeMode.LIGHT)
    @Test fun capture_31_tiktok_comments_light() = captureScreen("android_31_tiktok_comments_light.png", "tiktok_comments", "comments", KruzThemeMode.LIGHT)
    @Test fun capture_32_squads_light() = captureScreen("android_32_squads_light.png", "squads", "k/tech-ng", KruzThemeMode.LIGHT)
    @Test fun capture_33_connections() = captureScreen("android_33_connections.png", "connections", "Followers")
    @Test fun capture_34_about_account() = captureScreen("android_34_about_account.png", "about_account", "About this account")
    @Test fun capture_35_compose_dark_v20() = captureScreen("android_35_compose_dark_v20.png", "compose_post", "Everyone can reply")
    @Test fun capture_36_x_thread_light_v20() = captureScreen("android_36_x_thread_light_v20.png", "x_thread", "Reply to @", KruzThemeMode.LIGHT)
    @Test fun capture_37_post_market_clean_v20() = captureScreen("android_37_post_market_clean_v20.png", "post_market", "Your portfolio")
    @Test fun capture_38_chat_room_clean_v20() = captureScreen("android_38_chat_room_clean_v20.png", "chat_room", "Active now")
    @Test fun capture_39_wallet_light() {
        captureScreen("android_39_wallet_light.png", "wallet", "Non-cash", KruzThemeMode.LIGHT)
        assert(composeRule.onAllNodesWithText("\$MORE", substring = true).fetchSemanticsNodes().isEmpty()) {
            "Unexpected \$MORE currency prefix in Wallet"
        }
        assert(composeRule.onAllNodesWithText("\$RUST", substring = true).fetchSemanticsNodes().isEmpty()) {
            "Unexpected \$RUST currency prefix in Wallet"
        }
    }
    @Test fun capture_40_share_pulse() = captureScreen("android_40_share_pulse.png", "share_pulse", "Share post")
    @Test fun capture_41_share_squad() = captureScreen("android_41_share_squad.png", "share_squad", "Share thread")
    @Test fun capture_42_share_reel() = captureScreen("android_42_share_reel.png", "share_reel", "Send to")
    @Test fun capture_43_reels_repost_note() = captureScreen("android_43_reels_repost_note.png", "reels_repost_note", "Edit thought")
    @Test fun capture_44_creator_studio_light() = captureScreen("android_44_creator_studio_light.png", "creator_studio", "28-day reach", KruzThemeMode.LIGHT)
    @Test fun capture_45_profile_kz_tab() {
        captureScreen("android_45_profile_kz_tab.png", "profile_kz", "Invested")
        assert(composeRule.onAllNodesWithText("MORE", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected MORE backed post card on profile KZ tab"
        }
    }
    @Test fun capture_46_verified_sheet_v22() {
        captureScreen("android_46_verified_sheet_v22.png", "verified_sheet", "Verified account")
        assert(composeRule.onAllNodesWithText("Affiliated with", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected Affiliated with badge row on verified sheet"
        }
    }
    @Test fun capture_47_reels_repost_single_pill() {
        captureScreen("android_47_reels_repost_single_pill.png", "reels_repost_pill", "Lagos morning cardio")
        assert(composeRule.onAllNodesWithText("You reposted", substring = true).fetchSemanticsNodes().isEmpty()) {
            "Expected note to replace 'You reposted' inside one single pill"
        }
    }
    @Test fun capture_48_chat_scroll_fab() = captureScreen("android_48_chat_scroll_fab.png", "chat_room_scrolled", "Adaeze Okafor")
    @Test fun capture_49_premium_gov_org() {
        captureScreen("android_49_premium_gov_org.png", "premium_org", "Campus & SUG Official")
        assert(composeRule.onAllNodesWithText("Starter Org", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected Starter Org card in Organizations tab"
        }
    }
    @Test fun capture_50_compose_media_order() = captureScreen(
        "android_50_compose_media_order.png",
        "compose_with_photo",
        "Add to thread",
        previewData = TestFixtures.samplePreviewData(composeInitialMediaRes = R.drawable.post_campus),
    )
    @Test fun capture_51_pulse_top_fade() = captureScreen("android_51_pulse_top_fade.png", "pulse_top_fade", "Campus Wi-Fi")
    @Test fun capture_52_compose_thread_photo() {
        captureScreen(
            "android_52_compose_thread_photo.png",
            "compose_thread_photo",
            "dfhh",
            previewData = TestFixtures.samplePreviewData(
                composeInitialThreadDrafts = listOf(
                    com.kruz.app.ui.screens.ComposeThreadEntry("dfhh", R.drawable.post_campus),
                    com.kruz.app.ui.screens.ComposeThreadEntry("", null),
                ),
            ),
        )
        assert(composeRule.onAllNodesWithText("Add to this thread", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected second thread reply prompt"
        }
        assert(composeRule.onAllNodesWithText("1/2", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected 1/2 counter badge on post #1"
        }
        assert(composeRule.onAllNodesWithText("2/2", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected 2/2 counter badge on post #2"
        }
    }
    @Test fun capture_53_reddit_thread_light() = captureScreen("android_53_reddit_thread_light.png", "reddit_thread", "k/confessions", KruzThemeMode.LIGHT)
    @Test fun capture_54_vibe_connected() = captureScreen("android_54_vibe_connected.png", "vibe_connected", "01:")
    @Test fun capture_55_vibe_voice() = captureScreen("android_55_vibe_voice.png", "vibe_voice", "Voice")
    @Test fun capture_56_story_viewer() = captureScreen("android_56_story_viewer.png", "story_viewer", "Reply to")
    @Test fun capture_57_story_composer() = captureScreen("android_57_story_composer.png", "story_composer", "Your Story")
    @Test fun capture_58_compose_multi_media() = captureScreen(
        "android_58_compose_multi_media.png",
        "compose_multi_media",
        "Fortune",
        previewData = TestFixtures.samplePreviewData(
            composeInitialThreadDrafts = listOf(
                com.kruz.app.ui.screens.ComposeThreadEntry(
                    "Fortune",
                    R.drawable.post_campus,
                    listOf(
                        com.kruz.app.model.PostMediaItem(R.drawable.post_campus),
                        com.kruz.app.model.PostMediaItem(R.drawable.post_tech_desk),
                        com.kruz.app.model.PostMediaItem(R.drawable.reel_campus_skit),
                    ),
                ),
            ),
        ),
    )
    @Test fun capture_59_pulse_multi_media() = captureScreen("android_59_pulse_multi_media.png", "pulse_multi_media", "0:18")
    @Test fun capture_60_search_explore() = captureScreen("android_60_search_explore.png", "search_explore", "Trending")
    @Test fun capture_61_search_results() = captureScreen("android_61_search_results.png", "search_results", "Reels")
    @Test fun capture_62_welcome() = captureScreen("android_62_welcome.png", "welcome", "Get Started")
    @Test fun capture_63_login() = captureScreen("android_63_login.png", "login", "Welcome back")
    @Test fun capture_64_signup_account() = captureScreen("android_64_signup_account.png", "signup_account", "Create your account")
    @Test fun capture_65_signup_password() = captureScreen("android_65_signup_password.png", "signup_password", "You'll need a password")
    @Test fun capture_66_signup_username() = captureScreen("android_66_signup_username.png", "signup_username", "What should we call you?")
    @Test fun capture_67_signup_hub() = captureScreen("android_67_signup_hub.png", "signup_hub", "Pick your home hub")
    @Test fun capture_68_signup_interests() = captureScreen("android_68_signup_interests.png", "signup_interests", "What do you want to see?")
    @Test fun capture_69_signup_starter() = captureScreen("android_69_signup_starter.png", "signup_starter", "Create account")
    @Test fun capture_70_pulse_ptr() = captureScreen("android_70_pulse_ptr.png", "pulse_ptr", "kruz")
    @Test fun capture_70_pulse_ptr_dim() = captureScreen("android_70_pulse_ptr_dim.png", "pulse_ptr", "kruz", KruzThemeMode.OLED)
    @Test fun capture_70_pulse_ptr_light() = captureScreen("android_70_pulse_ptr_light.png", "pulse_ptr", "kruz", KruzThemeMode.LIGHT)
    @Test fun capture_71_chat_dm_info() = captureScreen("android_71_chat_dm_info.png", "chat_dm_info", "Conversation info", KruzThemeMode.LIGHT)
    @Test fun capture_72_campus_picker() {
        captureScreen("android_72_campus_picker.png", "campus_picker", "Switch campus", KruzThemeMode.DARK)
        assert(com.kruz.app.model.NIGERIAN_UNIVERSITIES.any { it.code == "UNILESA" && it.fullName == "University of Ilesa" }) {
            "Expected UNILESA for University of Ilesa"
        }
        assert(com.kruz.app.model.NIGERIAN_UNIVERSITIES.none { it.code == "UIL-OS" || it.code.endsWith("2") || it.studentsCount.isNotBlank() }) {
            "Unexpected legacy UIL-OS, *2 duplicate code, or non-empty studentsCount in NIGERIAN_UNIVERSITIES"
        }
    }
    @Test fun capture_73_chat_message_actions() = captureScreen("android_73_chat_message_actions.png", "chat_msg_actions", "Unsend", KruzThemeMode.DARK)
    @Test fun capture_74_media_lightbox() = captureScreen("android_74_media_lightbox.png", "media_lightbox", "1 / 2", KruzThemeMode.DARK)
    @Test fun capture_75_in_app_browser() = captureScreen("android_75_in_app_browser.png", "in_app_browser", "kruz.ng", KruzThemeMode.DARK)
    @Test fun capture_76_empty_pulse_launch() = captureScreen("android_76_empty_pulse_launch.png", "pulse", "Your feed is ready", KruzThemeMode.DARK, previewData = null)

    @Test fun capture_77_empty_pulse_swipe_locked() {
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.setBackgroundColor(Color.BLACK)
        }
        composeRule.setContent {
            KruzAppRoot(initialPreviewRoute = "pulse", initialThemeMode = KruzThemeMode.DARK, previewData = null)
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assert(composeRule.onAllNodesWithText("kruz", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected top header 'kruz' to stay visible after swipeUp on non-scrollable empty feed"
        }
        assert(composeRule.onAllNodesWithText("Home", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected bottom nav 'Home' to stay visible after swipeUp on non-scrollable empty feed"
        }
        composeRule.runOnUiThread {
            val view = composeRule.activity.window.decorView
            val w = view.width.coerceAtLeast(780)
            val h = view.height.coerceAtLeast(1688)
            val widthSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            view.measure(widthSpec, heightSpec)
            view.layout(0, 0, w, h)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.BLACK)
            view.draw(canvas)
            FileOutputStream(File(outputDir, "android_77_empty_pulse_swipe_locked.png")).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
        }
    }

    @Test fun capture_78_empty_profile_zero_stats() {
        captureScreen("android_78_empty_profile_zero_stats.png", "profile", "0", KruzThemeMode.DARK, previewData = null)
        listOf("412", "2,840", "1.9K", "GDG UNILAG").forEach { fake ->
            assert(composeRule.onAllNodesWithText(fake, substring = true).fetchSemanticsNodes().isEmpty()) {
                "Unexpected demo text '$fake' on empty profile"
            }
        }
    }

    @Test fun capture_79_empty_creator_studio() {
        captureScreen("android_79_empty_creator_studio.png", "creator_studio", "28-day reach", KruzThemeMode.DARK, previewData = null)
        listOf("184.2K", "+684", "+24.8%").forEach { fake ->
            assert(composeRule.onAllNodesWithText(fake, substring = true).fetchSemanticsNodes().isEmpty()) {
                "Unexpected demo metric '$fake' on empty creator studio"
            }
        }
    }

    @Test fun capture_80_compose_real_gallery() {
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.setBackgroundColor(Color.BLACK)
        }
        composeRule.setContent {
            KruzAppRoot(initialPreviewRoute = "compose_post", initialThemeMode = KruzThemeMode.DARK, previewData = null)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Photos").performClick()
        composeRule.waitForIdle()
        assert(composeRule.onAllNodesWithText("Photos (0/4)", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected Photos (0/4) tab in real gallery tray"
        }
        assert(composeRule.onAllNodesWithText("Gallery", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected real Gallery picker button in compose tray"
        }
        composeRule.runOnUiThread {
            val view = composeRule.activity.window.decorView
            val w = view.width.coerceAtLeast(780)
            val h = view.height.coerceAtLeast(1688)
            val widthSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            view.measure(widthSpec, heightSpec)
            view.layout(0, 0, w, h)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.BLACK)
            view.draw(canvas)
            FileOutputStream(File(outputDir, "android_80_compose_real_gallery.png")).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
        }
    }

    @Test fun capture_81_story_composer_clean() {
        captureScreen("android_81_story_composer_clean.png", "story_composer", "Your Story", KruzThemeMode.DARK, previewData = null)
        assert(composeRule.onAllNodesWithText("Gallery", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected real Gallery picker in Story Composer"
        }
    }

    @Test fun capture_82_create_community() {
        captureScreen("android_82_create_community.png", "create_community", "Create community", KruzThemeMode.DARK, previewData = null)
        assert(composeRule.onAllNodesWithText("Community rules", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected Community rules builder in Create community screen"
        }
    }

    @Test fun capture_83_create_group() {
        captureScreen("android_83_create_group.png", "create_group", "New group chat", KruzThemeMode.DARK, previewData = null)
        assert(composeRule.onAllNodesWithText("Group rules", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected Group rules builder in Create group chat screen"
        }
    }

    @Test fun capture_84_join_group() {
        captureScreen("android_84_join_group.png", "join_group", "Join a group chat", KruzThemeMode.DARK, previewData = null)
        assert(composeRule.onAllNodesWithText("Invite code", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected Invite code input in Join group sheet"
        }
        listOf("OAU Tech Guild", "UI Design Club", "LASU Creators").forEach { fake ->
            assert(composeRule.onAllNodesWithText(fake, substring = true).fetchSemanticsNodes().isEmpty()) {
                "Unexpected demo server '$fake' in Join group sheet"
            }
        }
    }

    @Test fun capture_85_image_cropper() {
        captureScreen("android_85_image_cropper.png", "image_cropper", "Move and scale", KruzThemeMode.DARK, previewData = null)
        assert(composeRule.onAllNodesWithText("Apply", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected Apply button in X-style image cropper"
        }
    }

    @Test fun capture_86_squads_empty_clean() {
        captureScreen("android_86_squads_empty_clean.png", "squads_empty", "No Squads yet", KruzThemeMode.DARK, previewData = null)
        assert(composeRule.onAllNodesWithText("Create community", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected Create community CTA in empty Squads view"
        }
        listOf("k/confessions", "k/tech-ng", "k/side-hustle", "k/unilag").forEach { fake ->
            assert(composeRule.onAllNodesWithText(fake, substring = true).fetchSemanticsNodes().isEmpty()) {
                "Unexpected demo community '$fake' in empty Squads view"
            }
        }
    }
}
