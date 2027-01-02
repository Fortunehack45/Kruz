package com.kruz.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import com.kruz.app.model.CustomEmojiItem
import com.kruz.app.model.DraftThreadItemPayload
import com.kruz.app.model.PostMediaItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.ui.components.KruzCustomEmojiRegistry
import com.kruz.app.ui.components.KruzRichInputVisualTransformation
import com.kruz.app.ui.components.KruzRichTextField
import com.kruz.app.ui.components.KruzThreadPreviewRail
import com.kruz.app.ui.components.cleanPartialCustomEmojiDeletion
import com.kruz.app.ui.screens.ComposeScreen
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class KruzComposeQuoteAndInputTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sampleEmojiId = "12345678-1234-1234-1234-1234567890ab"
    private val sampleEmojiToken = "<a:hype:$sampleEmojiId>"

    private fun buildQuotedPost(
        id: String,
        body: String,
        mediaCount: Int,
        authorName: String = "NotWeird",
        handle: String = "adel",
    ): PulsePostItem {
        val media = (1..mediaCount).map { idx ->
            PostMediaItem(url = "https://example.com/media_$idx.jpg", isVideo = false)
        }
        return PulsePostItem(
            id = id,
            authorName = authorName,
            handle = handle,
            campus = "UNILAG",
            initials = "NW",
            accentHex = 0xFFFF4F04,
            isSquareAvatar = false,
            verified = true,
            affiliatedOrg = null,
            timeAgo = "6h",
            timestampFull = "6h",
            body = body,
            mediaItems = media,
            views = 120,
            likes = 12,
            reposts = 3,
        )
    }

    @Test
    fun richInputVisualTransformation_plainHighlightsUseIdentityMapping() {
        val raw = "Hey @adel check #kruz in k/tech https://kruz.app"
        val tx = KruzRichInputVisualTransformation(Color(0xFFFF4F04))
        val transformed = tx.filter(AnnotatedString(raw))

        assertEquals(raw, transformed.text.text)
        assertEquals(OffsetMapping.Identity, transformed.offsetMapping)
        assertTrue(transformed.text.spanStyles.size >= 4)
    }

    @Test
    fun richInputVisualTransformation_customEmojiMapsMonotonicallyAndStaysInBounds() {
        val raw = "Yo $sampleEmojiToken @adel fire $sampleEmojiToken!"
        val tx = KruzRichInputVisualTransformation(Color(0xFFFF4F04))
        val transformed = tx.filter(AnnotatedString(raw))

        val disp = transformed.text.text
        val expectedDisp = "Yo \u3000 @adel fire \u3000!"
        assertEquals(expectedDisp, disp)
        assertTrue(transformed.text.spanStyles.isNotEmpty())

        var prevTransformed = 0
        for (i in 0..raw.length) {
            val mapped = transformed.offsetMapping.originalToTransformed(i)
            assertTrue("originalToTransformed($i)=$mapped out of bounds", mapped in 0..disp.length)
            assertTrue("originalToTransformed non-monotonic at $i: $mapped < $prevTransformed", mapped >= prevTransformed)
            prevTransformed = mapped
        }

        var prevOrig = 0
        for (i in 0..disp.length) {
            val mapped = transformed.offsetMapping.transformedToOriginal(i)
            assertTrue("transformedToOriginal($i)=$mapped out of bounds", mapped in 0..raw.length)
            assertTrue("transformedToOriginal non-monotonic at $i: $mapped < $prevOrig", mapped >= prevOrig)
            prevOrig = mapped
        }

        assertEquals(0, transformed.offsetMapping.originalToTransformed(-1))
        assertEquals(disp.length, transformed.offsetMapping.originalToTransformed(raw.length + 10))
        assertEquals(0, transformed.offsetMapping.transformedToOriginal(-1))
        assertEquals(raw.length, transformed.offsetMapping.transformedToOriginal(disp.length + 10))
    }

    @Test
    fun cleanPartialCustomEmojiDeletion_deletesEntireTokenAtomically() {
        val prev = TextFieldValue("Hi $sampleEmojiToken!", TextRange(3 + sampleEmojiToken.length))
        val afterBackspace = TextFieldValue(
            text = "Hi " + sampleEmojiToken.dropLast(1) + "!",
            selection = TextRange(2 + sampleEmojiToken.length),
        )
        val cleaned = cleanPartialCustomEmojiDeletion(prev, afterBackspace)
        assertEquals("Hi !", cleaned.text)
        assertEquals(TextRange(3), cleaned.selection)

        val plainPrev = TextFieldValue("Hello", TextRange(5))
        val plainNext = TextFieldValue("Hell", TextRange(4))
        assertEquals(plainNext, cleanPartialCustomEmojiDeletion(plainPrev, plainNext))

        val crossPrev = TextFieldValue("Yo $sampleEmojiToken ok", TextRange(4 + sampleEmojiToken.length))
        val crossNext = TextFieldValue("Yo <a:hype: ok", TextRange(11))
        val crossCleaned = cleanPartialCustomEmojiDeletion(crossPrev, crossNext)
        assertEquals("Yo  ok", crossCleaned.text)
        assertEquals(TextRange(3), crossCleaned.selection)
    }

    @Test
    fun composeScreen_quotePulseWithOneTwoThreeMedia_doesNotCrash() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.OLED)
        var currentQuoted by mutableStateOf(buildQuotedPost("p-1", "Pulse quote with 1 media", 1))
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                ComposeScreen(
                    campus = "UNILAG",
                    initialMode = "Post",
                    quotedPost = currentQuoted,
                    userHandle = "fortune",
                    onClose = {},
                )
            }
        }
        listOf(1, 2, 3).forEach { count ->
            if (count > 1) {
                composeRule.runOnUiThread {
                    currentQuoted = buildQuotedPost("p-$count", "Pulse quote with $count media", count)
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Pulse quote with $count media").assertExists()
        }
    }

    @Test
    fun composeScreen_quoteSquadWithMedia_doesNotCrash() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val squadTitle = "Exam hall gist"
        val squadBody = "Who else saw that invigilator?"
        val quotedSquad = buildQuotedPost(
            id = "sq-1",
            body = listOf(squadTitle, squadBody).filter { it.isNotBlank() }.joinToString("\n"),
            mediaCount = 1,
            authorName = "k/campus",
            handle = "adel",
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                ComposeScreen(
                    campus = "UNILAG",
                    initialMode = "Post",
                    quotedPost = quotedSquad,
                    userHandle = "fortune",
                    onClose = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("k/campus").assertExists()
    }

    @Test
    fun scheduledThreadPreviewRail_withMediaItems_doesNotCrash() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.OLED)
        val items = listOf(
            DraftThreadItemPayload(
                body = "First scheduled post",
                mediaUrls = listOf("https://example.com/a.jpg"),
            ),
            DraftThreadItemPayload(
                body = "Second scheduled post",
                mediaUrls = listOf("https://example.com/b.jpg", "https://example.com/c.jpg"),
            ),
            DraftThreadItemPayload(
                body = "Third scheduled post",
                mediaUrls = listOf(
                    "https://example.com/d.jpg",
                    "https://example.com/e.jpg",
                    "https://example.com/f.jpg",
                ),
            ),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzThreadPreviewRail(
                    items = items,
                    authorName = "Fortune",
                    authorHandle = "fortune",
                    authorAvatarUrl = null,
                    statusLabel = "Scheduled",
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First scheduled post").assertExists()
    }

    @Test
    fun kruzRichTextField_bothOverloadsRenderPlainMentionAndCustomEmojiWithoutCrash() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        KruzCustomEmojiRegistry.registerLocal(
            CustomEmojiItem(
                id = sampleEmojiId,
                shortcode = "hype",
                imageUrl = "https://example.com/hype.gif",
                isAnimated = true,
                creatorId = "u-me",
            ),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                var tfv by remember {
                    mutableStateOf(TextFieldValue("Hi @adel $sampleEmojiToken", TextRange(8)))
                }
                var raw by remember { mutableStateOf("Plain @kruz post") }
                Column(modifier = Modifier.fillMaxWidth()) {
                    KruzRichTextField(
                        value = tfv,
                        onValueChange = { tfv = it },
                        placeholder = "Write a message",
                        maxLength = 120,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    KruzRichTextField(
                        value = raw,
                        onValueChange = { raw = it },
                        placeholder = "Add another post",
                        maxLength = 280,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }
}
