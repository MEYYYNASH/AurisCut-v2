package com.auriscut.app.ui.screens.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesomeMotion
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.data.model.AppTheme
import com.auriscut.app.data.model.AspectRatio
import com.auriscut.app.ui.components.AurisAnimatedBrandIcon
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.PlayCutLoader
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.theme.AURIScutTheme
import kotlinx.coroutines.launch

private val BrandYellow = Color(0xFFFFB020)
private val BrandInk = Color(0xFF1C1503)

private data class OnboardingPageSpec(
    val badge: String,
    val title: String,
    val subtitle: String,
    val highlights: List<Pair<ImageVector, String>>
)

private val OnboardingPages = listOf(
    OnboardingPageSpec(
        badge = "WELCOME TO AURISCUT 2.2.0",
        title = "Calm, precision mobile video editing",
        subtitle = "Every tool, effect, and setting opens in a smooth timeline-capped bottom sheet—so your 9:16 video preview never jumps or shrinks.",
        highlights = listOf(
            Icons.Outlined.Layers to "Multi-track Video, Overlay, Text & Audio",
            Icons.Outlined.Tune to "40-step Undo/Redo with instant autosave",
            Icons.Outlined.ClosedCaption to "200+ fonts, .TTF/.OTF import & live word highlight"
        )
    ),
    OnboardingPageSpec(
        badge = "PRO MOTION & AUDIO ENGINE",
        title = "Real Frame Motion Blur & Song Search",
        subtitle = "Smooth fast cuts with multi-pass frame-displacement Motion Blur (1–6 Times, Forward/Backward/Both) and import tracks straight onto your timeline.",
        highlights = listOf(
            Icons.Outlined.AutoAwesomeMotion to "Real neighboring-frame Motion Blur Studio",
            Icons.Outlined.MusicNote to "YouTube Song Search & high-density waveforms",
            Icons.Outlined.HighQuality to "4K 60fps export with background notification"
        )
    ),
    OnboardingPageSpec(
        badge = "PERSONALIZE YOUR STUDIO",
        title = "Pick your default theme & canvas",
        subtitle = "Choose how your studio looks and your default project format. You can change these anytime in Project Settings.",
        highlights = listOf(
            Icons.Outlined.Palette to "5 curated studio themes with zero visual clutter",
            Icons.Outlined.VideoLibrary to "Default aspect ratio for new projects",
            Icons.Outlined.Speed to "Hardware-accelerated Media3 & OpenGL ES 2.0"
        )
    )
)

/**
 * Compact, smooth first-time user onboarding flow with horizontal pager,
 * interactive compact Play Icon & PlayCutLoader preview, and quick studio setup.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AurisOnboardingOverlay(
    currentTheme: AppTheme,
    currentAspectRatio: AspectRatio,
    onSelectTheme: (AppTheme) -> Unit,
    onSelectAspectRatio: (AspectRatio) -> Unit,
    onFinishOnboarding: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { OnboardingPages.size })
    val isLastPage = pagerState.currentPage == OnboardingPages.lastIndex

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("first_user_onboarding_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 480.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ── Top Bar: Compact animated brand mark + Skip button ───────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AurisAnimatedBrandIcon(
                        size = 30.dp,
                        showAmbientGlow = false
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "AURIS",
                            style = typography.labelLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                letterSpacing = (-0.4).sp
                            ),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "cut",
                            style = typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                letterSpacing = (-0.4).sp
                            ),
                            color = BrandYellow
                        )
                    }
                }

                if (!isLastPage) {
                    Text(
                        text = "Skip",
                        style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                onFinishOnboarding()
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("onboarding_skip_button")
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = BrandYellow.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "READY",
                            style = typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                letterSpacing = 1.sp
                            ),
                            color = BrandYellow,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // ── Center: Smooth Horizontal Pager ──────────────────────────────
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) { pageIndex ->
                val page = OnboardingPages[pageIndex]
                val pageOffset = (pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction
                val cardScale by animateFloatAsState(
                    targetValue = (1f - kotlin.math.abs(pageOffset) * 0.06f).coerceIn(0.92f, 1f),
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "onboarding_page_scale"
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = cardScale
                            scaleY = cardScale
                            alpha = (1f - kotlin.math.abs(pageOffset) * 0.35f).coerceIn(0.5f, 1f)
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Compact hero visual card per step
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when (pageIndex) {
                            0 -> {
                                // Step 1: Compact interactive Play Icon + Mini Timeline preview
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AurisAnimatedBrandIcon(
                                        size = 76.dp,
                                        showAmbientGlow = true
                                    )
                                    // Mini calm timeline tracks pill preview
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surfaceElevated)
                                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MiniTrackPreviewRow(
                                            icon = Icons.Outlined.VideoLibrary,
                                            label = "V1 · 1080p 60fps Clip",
                                            accent = colors.accent,
                                            badge = "MB",
                                            widthFraction = 0.92f
                                        )
                                        MiniTrackPreviewRow(
                                            icon = Icons.Outlined.ClosedCaption,
                                            label = "Word-by-Word Auto Captions",
                                            accent = BrandYellow,
                                            badge = "CC",
                                            widthFraction = 0.76f
                                        )
                                        MiniTrackPreviewRow(
                                            icon = Icons.Outlined.GraphicEq,
                                            label = "A1 · Beat-Synced Soundtrack",
                                            accent = colors.teal,
                                            badge = "WAV",
                                            widthFraction = 0.85f
                                        )
                                    }
                                }
                            }

                            1 -> {
                                // Step 2: Motion Blur + compact PlayCutLoader live preview
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(colors.surfaceElevated)
                                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(
                                                text = "Motion Blur Studio",
                                                style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = "Blur 65 · Blend 40 · Both · 4 Times",
                                                style = typography.caption,
                                                color = colors.textSecondary
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = BrandYellow.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = "REAL FRAMES",
                                                style = typography.labelSmall.copy(
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = BrandYellow,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    // Compact PlayCutLoader inline demo
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(colors.surfaceElevated)
                                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        PlayCutLoader(
                                            text = "Searching YouTube",
                                            iconSize = 26.dp,
                                            surfaceBackgroundColor = colors.surfaceElevated
                                        )
                                    }
                                }
                            }

                            else -> {
                                // Step 3: Interactive Theme & Default Aspect Ratio Picker
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "STUDIO THEME",
                                        style = typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.8.sp
                                        ),
                                        color = colors.textSecondary
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AppTheme.entries.forEach { theme ->
                                            val selected = currentTheme == theme
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(
                                                        if (selected) colors.accent.copy(alpha = 0.18f)
                                                        else colors.surfaceElevated
                                                    )
                                                    .border(
                                                        width = if (selected) 1.5.dp else 1.dp,
                                                        color = if (selected) colors.accent else colors.borderSubtle,
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable {
                                                        haptic(AurisHaptics.TICK)
                                                        onSelectTheme(theme)
                                                    }
                                                    .padding(horizontal = 11.dp, vertical = 7.dp)
                                            ) {
                                                Text(
                                                    text = theme.label,
                                                    style = typography.labelSmall.copy(
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = if (selected) colors.accent else colors.textPrimary
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "DEFAULT CANVAS RATIO",
                                        style = typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.8.sp
                                        ),
                                        color = colors.textSecondary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            AspectRatio.VERTICAL_9_16,
                                            AspectRatio.HORIZONTAL_16_9,
                                            AspectRatio.SQUARE_1_1,
                                            AspectRatio.PORTRAIT_4_5
                                        ).forEach { ratio ->
                                            val selected = currentAspectRatio == ratio
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(
                                                        if (selected) BrandYellow.copy(alpha = 0.18f)
                                                        else colors.surfaceElevated
                                                    )
                                                    .border(
                                                        width = if (selected) 1.5.dp else 1.dp,
                                                        color = if (selected) BrandYellow else colors.borderSubtle,
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable {
                                                        haptic(AurisHaptics.TICK)
                                                        onSelectAspectRatio(ratio)
                                                    }
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = ratio.label,
                                                    style = typography.labelSmall.copy(
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = if (selected) BrandYellow else colors.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Badge pill
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = BrandYellow.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = page.badge,
                            style = typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = BrandYellow,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Title & Subtitle
                    Text(
                        text = page.title,
                        style = typography.headlineSmall.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 25.sp
                        ),
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = page.subtitle,
                        style = typography.bodySmall.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        ),
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Compact feature checklist cards
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        page.highlights.forEach { (icon, text) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BrandYellow.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = BrandYellow,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = text,
                                    style = typography.bodySmall.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            // ── Bottom Bar: Animated Page Indicators + Primary Action Button ─
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OnboardingPages.indices.forEach { idx ->
                        val active = pagerState.currentPage == idx
                        val pillWidth by animateDpAsState(
                            targetValue = if (active) 22.dp else 7.dp,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "onboarding_dot_w"
                        )
                        val pillColor by animateColorAsState(
                            targetValue = if (active) BrandYellow else colors.borderSubtle,
                            animationSpec = tween(220),
                            label = "onboarding_dot_col"
                        )
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .width(pillWidth)
                                .clip(CircleShape)
                                .background(pillColor)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BrandYellow)
                        .clickable {
                            haptic(AurisHaptics.CLICK)
                            if (!isLastPage) {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        page = pagerState.currentPage + 1,
                                        animationSpec = tween(320, easing = FastOutSlowInEasing)
                                    )
                                }
                            } else {
                                onFinishOnboarding()
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("onboarding_next_or_start_button"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedContent(
                        targetState = isLastPage,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "onboarding_cta_text"
                    ) { last ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (last) "Start Editing" else "Continue",
                                style = typography.labelLarge.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp
                                ),
                                color = BrandInk
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = BrandInk,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniTrackPreviewRow(
    icon: ImageVector,
    label: String,
    accent: Color,
    badge: String,
    widthFraction: Float
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1
            )
        }
        Surface(
            shape = RoundedCornerShape(5.dp),
            color = accent.copy(alpha = 0.24f)
        ) {
            Text(
                text = badge,
                style = typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                color = accent,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}
