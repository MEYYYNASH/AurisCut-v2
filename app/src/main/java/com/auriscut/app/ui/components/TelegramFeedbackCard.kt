package com.auriscut.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.BuildConfig
import com.auriscut.app.R
import com.auriscut.app.ui.theme.AURIScutTheme

const val TELEGRAM_FEEDBACK_HANDLE = "@MeyyS2A"
const val TELEGRAM_FEEDBACK_URL = "https://t.me/MeyyS2A"

fun openTelegramFeedback(context: Context, topic: String = "", note: String = "") {
    val payload = buildString {
        if (topic.isNotBlank()) append("[$topic] ")
        if (note.isNotBlank()) {
            append(note.trim())
        } else {
            append("Hi! Feedback / Feature request for AURIScut v${BuildConfig.VERSION_NAME}: ")
        }
    }
    val encoded = Uri.encode(payload)
    val webUri = Uri.parse("$TELEGRAM_FEEDBACK_URL?text=$encoded")
    val intent = Intent(Intent.ACTION_VIEW, webUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_FEEDBACK_URL)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }
}

fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

/**
 * Sleek glass Feedback & Feature Request Card linking directly to Telegram @MeyyS2A.
 * Shown on Home for the first 3 sessions (with dismiss option), and permanently inside Settings.
 */
@Composable
fun TelegramFeedbackCard(
    showDismiss: Boolean,
    onDismiss: () -> Unit = {},
    onSent: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val context = LocalContext.current

    val topics = remember { listOf("Feature Request", "Font Request", "Bug Report", "Feedback") }
    var selectedTopic by remember { mutableStateOf(topics.first()) }
    var quickNote by remember { mutableStateOf("") }
    var expandedComposer by remember { mutableStateOf(false) }

    val telegramBlue = Color(0xFF29A9EB)

    AurisGlassCard(
        cornerRadius = 22.dp,
        borderColor = telegramBlue.copy(alpha = 0.42f),
        contentPadding = PaddingValues(16.dp),
        modifier = modifier.testTag("telegram_feedback_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(listOf(telegramBlue, colors.teal))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Send,
                    contentDescription = "Telegram Feedback",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Feedback & Feature Request",
                        style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                }
                Text(
                    text = "Suggest features, fonts or report bugs to $TELEGRAM_FEEDBACK_HANDLE",
                    style = typography.caption,
                    color = colors.textSecondary
                )
            }
            if (showDismiss) {
                IconButton(
                    onClick = {
                        haptic(AurisHaptics.TICK)
                        onDismiss()
                    },
                    modifier = Modifier.size(30.dp).testTag("feedback_card_dismiss")
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Dismiss Feedback Card",
                        tint = colors.textTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Quick topic chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            topics.forEach { topic ->
                val active = selectedTopic == topic
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) telegramBlue.copy(alpha = 0.20f) else colors.surfaceHighest.copy(alpha = 0.65f))
                        .border(
                            1.dp,
                            if (active) telegramBlue.copy(alpha = 0.65f) else colors.borderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            selectedTopic = topic
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = topic,
                        style = typography.labelSmall.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (active) telegramBlue else colors.textSecondary
                    )
                }
            }
        }

        if (expandedComposer) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = quickNote,
                onValueChange = { quickNote = it },
                placeholder = { Text("Describe your idea or request…", style = typography.bodySmall) },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("feedback_note_input")
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.horizontalGradient(listOf(telegramBlue, colors.teal)))
                    .clickable {
                        haptic(AurisHaptics.CLICK)
                        openTelegramFeedback(context, selectedTopic, quickNote)
                        onSent()
                    }
                    .testTag("feedback_send_telegram_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Send,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Send to $TELEGRAM_FEEDBACK_HANDLE",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }

            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(13.dp))
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        expandedComposer = !expandedComposer
                    }
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (expandedComposer) Icons.Outlined.ExpandLess else Icons.Outlined.EditNote,
                    contentDescription = "Write Note",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Polished About Us slide-up sheet inside Settings.
 */
@Composable
fun AboutUsSheet(
    onDismiss: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val context = LocalContext.current

    AurisApplyCancelSheet(
        title = "About AURIScut",
        subtitle = "Crafted for fast, expressive mobile video editing",
        applyLabel = "Contact $TELEGRAM_FEEDBACK_HANDLE",
        cancelLabel = "Close",
        onDismiss = onDismiss,
        onApply = {
            haptic(AurisHaptics.CLICK)
            openTelegramFeedback(context, "About Us", "")
            onDismiss()
        }
    ) {
        // Brand hero header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surfaceElevated)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Brush.linearGradient(listOf(colors.accent, colors.teal))),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.auriscut_logo),
                    contentDescription = "AURIScut Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "AURIScut Studio",
                    style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = typography.mono.copy(fontSize = 11.sp),
                    color = colors.teal
                )
            }
        }

        Text(
            text = "AURIScut is an independent Android multitrack video editor built with Kotlin, Jetpack Compose, and Media3. Designed for creators who want tactile on-canvas editing, 200+ custom video typography styles with personal font importing, multi-track audio mixing, and clean exports—all directly on your phone.",
            style = typography.bodySmall,
            color = colors.textSecondary
        )

        // Key highlights
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceElevated.copy(alpha = 0.72f))
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AboutInfoRow(Icons.Outlined.Person, "Creator & Community", "Telegram $TELEGRAM_FEEDBACK_HANDLE", colors.teal) {
                openTelegramFeedback(context, "Community", "")
            }
            HorizontalDivider(color = colors.borderSubtle)
            AboutInfoRow(Icons.Outlined.Code, "Open Releases & Source", BuildConfig.GITHUB_REPO, colors.accentLight) {
                openExternalUrl(context, BuildConfig.GITHUB_REPO_URL)
            }
            HorizontalDivider(color = colors.borderSubtle)
            AboutInfoRow(Icons.Outlined.FontDownload, "Typography Engine", "200 Built-in Styles + Custom .TTF/.OTF", colors.textPrimary, onClick = null)
        }
    }
}

@Composable
private fun AboutInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    valueColor: Color,
    onClick: (() -> Unit)?
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(colors.surfaceHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = valueColor, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = typography.caption, color = colors.textTertiary)
            Text(value, style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = valueColor)
        }
        if (onClick != null) {
            Icon(Icons.Outlined.OpenInNew, null, tint = colors.textTertiary, modifier = Modifier.size(15.dp))
        }
    }
}
