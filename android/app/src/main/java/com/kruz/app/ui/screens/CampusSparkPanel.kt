package com.kruz.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMediaImage
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class SparkDeckCard(
    val userId: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String?,
    val campus: String,
    val department: String,
    val level: String,
    val bio: String,
    val age: Int?,
    val intent: String,
    val sameCampus: Boolean,
    val sharedInterests: Int,
)

private val SPARK_INTENTS = listOf(
    "vibing" to "Just vibing",
    "study_date" to "Study date",
    "dating" to "Dating",
    "friends" to "New friends",
)

@Composable
fun CampusSparkPanel(
    campus: String,
    bottomChromeInsetDp: androidx.compose.ui.unit.Dp = 0.dp,
    onToast: (String) -> Unit,
    onOpenChat: ((String) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var enabled by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf("deck") } // "deck" | "matches" | "setup"
    var cards by remember { mutableStateOf<List<SparkDeckCard>>(emptyList()) }
    var matches by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var intent by remember { mutableStateOf("vibing") }
    var gender by remember { mutableStateOf("prefer_not_to_say") }
    var interestedIn by remember { mutableStateOf("everyone") }
    var campusOnly by remember { mutableStateOf(false) }
    var hideFollowing by remember { mutableStateOf(true) }
    var bioSpark by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var matchedPeer by remember { mutableStateOf<Pair<String, String?>?>(null) }

    suspend fun reload() {
        loading = true
        val deck = KruzSupabaseClient.getSparkDeck(20)
        enabled = deck?.optBoolean("enabled", false) ?: false
        val rawCards = deck?.optJSONArray("cards")
        cards = buildList {
            if (rawCards != null) {
                for (i in 0 until rawCards.length()) {
                    val o = rawCards.optJSONObject(i) ?: continue
                    add(
                        SparkDeckCard(
                            userId = o.optString("user_id"),
                            handle = o.optString("handle"),
                            displayName = o.optString("display_name", o.optString("handle")),
                            avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                            campus = o.optString("campus", "ALL"),
                            department = o.optString("department", ""),
                            level = o.optString("academic_level", ""),
                            bio = o.optString("bio", ""),
                            age = if (o.isNull("age")) null else o.optInt("age"),
                            intent = o.optString("intent", "vibing"),
                            sameCampus = o.optBoolean("same_campus", false),
                            sharedInterests = o.optInt("shared_interests", 0),
                        ),
                    )
                }
            }
        }
        val mArr = KruzSupabaseClient.listSparkMatches()
        matches = buildList {
            for (i in 0 until mArr.length()) {
                mArr.optJSONObject(i)?.let(this::add)
            }
        }
        deck?.optJSONObject("my_profile")?.let { mp ->
            intent = mp.optString("intent", "vibing")
            gender = mp.optString("gender", "prefer_not_to_say")
            interestedIn = mp.optString("interested_in", "everyone")
            campusOnly = mp.optBoolean("campus_only", false)
            hideFollowing = mp.optBoolean("hide_following", true)
            bioSpark = mp.optString("bio_spark", "")
        }
        loading = false
    }

    LaunchedEffect(Unit) { reload() }

    if (loading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Loading Campus Spark...", color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        return
    }

    if (!enabled || mode == "setup") {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 74.dp, bottom = 36.dp + bottomChromeInsetDp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text("18+ OPT-IN · LOW-KEY", color = Color(0xFFFF7A45), fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                Text("Campus Spark", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Meet students across ${if (campus == "ALL") "Nigerian campuses" else campus}. Hidden unless you turn it on — crushes stay silent unless mutual.",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                )
            }
            item {
                Text("INTENT", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPARK_INTENTS.take(2).forEach { (id, lbl) ->
                        val active = intent == id
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.1f))
                                .clickable { intent = id }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) { Text(lbl, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPARK_INTENTS.drop(2).forEach { (id, lbl) ->
                        val active = intent == id
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.1f))
                                .clickable { intent = id }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) { Text(lbl, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = bioSpark,
                    onValueChange = { if (it.length <= 140) bioSpark = it },
                    label = { Text("Spark line (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFFF4F04),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                        focusedLabelColor = Color(0xFFFF7A45),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = Color(0xFFFF4F04),
                        focusedContainerColor = Color.White.copy(alpha = 0.06f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
                    ),
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).clickable { campusOnly = !campusOnly }.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Only show my campus ($campus)", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (campusOnly) "ON" else "OFF", color = if (campusOnly) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.45f), fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).clickable { hideFollowing = !hideFollowing }.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Hide people I already follow", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (hideFollowing) "ON" else "OFF", color = if (hideFollowing) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.45f), fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                }
            }
            item {
                Button(
                    onClick = {
                        if (saving) return@Button
                        saving = true
                        scope.launch {
                            val res = KruzSupabaseClient.upsertDatingProfile(true, intent, gender, interestedIn, campusOnly, hideFollowing, bioSpark.trim())
                            saving = false
                            if (res?.optBoolean("ok", false) == true) {
                                onToast("Campus Spark is live!")
                                mode = "deck"
                                reload()
                            } else {
                                onToast(res?.optString("error").orEmpty().ifBlank { "Could not save Spark preferences." })
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04)),
                ) {
                    Text(if (saving) "Saving..." else if (enabled) "Save Preferences" else "Turn On Campus Spark", color = Color.White, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        return
    }

    val top = cards.firstOrNull()
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(top = 66.dp, start = 16.dp, end = 16.dp, bottom = 20.dp + bottomChromeInsetDp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("deck" to "Discover", "matches" to "Matches (${matches.size})").forEach { (id, lbl) ->
                        Box(
                            modifier = Modifier.clip(CircleShape).background(if (mode == id) Color(0xFFFF4F04) else Color.Transparent).clickable { mode = id }.padding(horizontal = 14.dp, vertical = 6.dp),
                        ) { Text(lbl, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                }
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.09f)).clickable { mode = "setup" },
                    contentAlignment = Alignment.Center,
                ) { Text("⚙", color = Color.White, fontSize = 15.sp) }
            }
            Spacer(Modifier.height(14.dp))

            if (mode == "matches") {
                if (matches.isEmpty()) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text("No matches yet. Send a Spark or Secret Crush.", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
                        items(matches) { m ->
                            val peer = m.optJSONObject("peer") ?: JSONObject()
                            val convId = KruzSupabaseClient.optClean(m, "conversation_id")
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF141418)).border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp)).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(peer.optString("display_name", "Student"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("@${peer.optString("handle")} · ${peer.optString("campus")}", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                                }
                                if (!convId.isNullOrBlank() && onOpenChat != null) {
                                    Button(onClick = { onOpenChat(convId) }, shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04))) {
                                        Text("Say hi", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (top != null) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(28.dp)).background(Color(0xFF141418)).border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(28.dp)),
                ) {
                    if (!top.avatarUrl.isNullOrBlank()) {
                        KruzMediaImage(resId = null, url = top.avatarUrl, contentDescription = top.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEA0C0C0E)))))
                    Column(modifier = Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                        Text("${top.displayName}${top.age?.let { ", $it" }.orEmpty()}", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
                        Text("@${top.handle} · ${top.campus}", color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp)
                        if (top.bio.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(top.bio, color = Color.White.copy(alpha = 0.92f), fontSize = 13.5.sp)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(58.dp).clip(CircleShape).background(Color(0xFF1A1A20)).border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape).clickable {
                            cards = cards.drop(1)
                            scope.launch { KruzSupabaseClient.submitSparkAction(top.userId, "pass") }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(KruzIcons.XBold, contentDescription = "Pass", tint = Color.White, modifier = Modifier.size(22.dp)) }
                    Box(
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFFF4F04)).clickable {
                            cards = cards.drop(1)
                            scope.launch {
                                val res = KruzSupabaseClient.submitSparkAction(top.userId, "like")
                                if (res?.optBoolean("matched", false) == true) {
                                    matchedPeer = top.displayName to KruzSupabaseClient.optClean(res, "conversation_id")
                                    reload()
                                }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(KruzIcons.HeartFill, contentDescription = "Spark", tint = Color.White, modifier = Modifier.size(26.dp)) }
                }
            } else {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("You're all caught up on Campus Spark.", color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
                }
            }
        }

        matchedPeer?.let { (name, convId) ->
            AlertDialog(
                onDismissRequest = { matchedPeer = null },
                title = { Text("It's a Spark!", fontWeight = FontWeight.Black) },
                text = { Text("You and $name sparked each other. Start chatting in DMs!") },
                confirmButton = {
                    if (!convId.isNullOrBlank() && onOpenChat != null) {
                        Button(onClick = { matchedPeer = null; onOpenChat(convId) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04))) { Text("Say hi") }
                    }
                },
                dismissButton = { TextButton(onClick = { matchedPeer = null }) { Text("Keep exploring") } },
            )
        }
    }
}
