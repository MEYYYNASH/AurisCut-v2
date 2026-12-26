package com.auriscut.app.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.auriscut.app.R
import com.auriscut.app.data.model.TextClipData
import com.auriscut.app.data.model.TextFillMode
import com.auriscut.app.data.repository.CustomFontRepository
import com.auriscut.app.data.repository.ImportedFont
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

enum class FontStyleCategory(val label: String, val targetCount: Int = 0) {
    ALL("All 500", 500),
    FAVORITES("Favorites", 0),
    RECENT("Recent", 0),
    KHMER("Khmer", 110),
    ENGLISH("English", 390),
    IMPORTED("Imported", 0),
    SANS_SERIF("Sans Serif", 100),
    SERIF("Serif", 40),
    DISPLAY("Display", 60),
    HANDWRITING("Handwriting", 50),
    SCRIPT("Script", 40),
    BOLD("Bold & Heavy", 50),
    GAMING("Gaming & Esports", 50),
    MODERN("Minimal & Modern", 40),
    RETRO("Retro & Vintage", 30),
    DECORATIVE("Decorative", 40)
}

enum class FontSortMode(val label: String) {
    POPULAR("Popular"),
    A_TO_Z("A–Z"),
    NEWEST("Newest")
}

enum class FontLanguageFilter(val label: String) {
    ALL("All Languages"),
    KHMER("Khmer 🇰🇭"),
    ENGLISH("English")
}

enum class LivePreviewMoodTag(
    val label: String,
    val badgeTitle: String,
    val defaultFontKey: String,
    val sampleTitle: String,
    val sampleKhmer: String
) {
    MODERN("Modern", "LIVE PREVIEW · MODERN", "outfit", "Mey Astra", "សួស្តី Mey Astra · រចនាអក្សរទំនើប"),
    GAMING("Gaming", "LIVE PREVIEW · GAMING", "orbitron", "CYBER ARENA", "កីឡាអេឡិចត្រូនិក · ជ័យជម្នះ"),
    ELEGANT("Elegant", "LIVE PREVIEW · ELEGANT", "playfair_display", "Maison Lumière", "សម្រស់និងភាពថ្លៃថ្នូរ"),
    MINIMAL("Minimal", "LIVE PREVIEW · MINIMAL", "space_grotesk", "Nordic Studio", "សាមញ្ញ ស្អាត និងច្បាស់លាស់"),
    CREATIVE("Creative", "LIVE PREVIEW · CREATIVE", "syne", "KINETIC FLOW", "គំនិតច្នៃប្រឌិតថ្មីៗ"),
    ROUNDED("Rounded", "LIVE PREVIEW · ROUNDED", "comfortaa", "Soft Horizon", "អក្សរមូលទន់ភ្លន់សម្រាប់វីដេអូ")
}

data class VideoFontStylePreset(
    val id: String,
    val name: String,
    val familyLabel: String,
    val fontKey: String,
    val category: FontStyleCategory,
    val isKhmer: Boolean = false,
    val popularityRank: Int = 1,
    val releaseOrder: Int = 1,
    val pairingFontKey: String = "inter",
    val pairingLabel: String = "Inter",
    val fontWeight: Int = 700,
    val isItalic: Boolean = false,
    val isAllCaps: Boolean = false,
    val letterSpacing: Float = 0f,
    val textColor: Long = 0xFFFFFFFF,
    val secondaryColor: Long = 0xFF00E5FF,
    val fillMode: TextFillMode = TextFillMode.SOLID,
    val backgroundColor: Long = 0x00000000,
    val shadowColor: Long = 0x99000000,
    val shadowRadius: Float = 4f,
    val outlineColor: Long = 0xFF000000,
    val outlineWidth: Float = 0f,
    val glowColor: Long = 0xFF2EEEDB,
    val glowIntensity: Float = 0f,
    val depth3d: Float = 0f
)

private data class BaseFontSpec(
    val key: String,
    val label: String,
    val resId: Int,
    val primaryCategory: FontStyleCategory,
    val isKhmer: Boolean = false,
    val pairingKey: String = "inter",
    val pairingLabel: String = "Inter"
)

private data class StyleTreatment(
    val code: String,
    val suffix: String,
    val weight: Int = 700,
    val italic: Boolean = false,
    val allCaps: Boolean = false,
    val letterSpacing: Float = 0f,
    val textColor: Long = 0xFFFFFFFF,
    val secondaryColor: Long = 0xFF2EEEDB,
    val fillMode: TextFillMode = TextFillMode.SOLID,
    val bgColor: Long = 0x00000000,
    val shadowColor: Long = 0xAA000000,
    val shadowRadius: Float = 4f,
    val outlineColor: Long = 0xFF000000,
    val outlineWidth: Float = 0f,
    val glowColor: Long = 0xFF2EEEDB,
    val glowIntensity: Float = 0f,
    val depth3d: Float = 0f
)

/**
 * 500 curated video typography styles backed by 50 real locally bundled Google Fonts (.ttf)
 * (including 11 authentic Khmer Unicode fonts + 39 English fonts across 10 categories)
 * plus seamless resolution of user-imported .ttf/.otf/.woff fonts from CustomFontRepository.
 */
object VideoFontCatalog {

    private val _favoriteFontIds = MutableStateFlow<Set<String>>(
        setOf("outfit_clean", "noto_sans_khmer_clean", "kantumruy_pro_clean", "bebas_neue_impact_yellow", "orbitron_neon_cyan")
    )
    val favoriteFontIds: StateFlow<Set<String>> = _favoriteFontIds.asStateFlow()

    private val _recentFontIds = MutableStateFlow<List<String>>(
        listOf("outfit_clean", "noto_sans_khmer_clean", "moul_gold_luxe", "anton_impact_yellow")
    )
    val recentFontIds: StateFlow<List<String>> = _recentFontIds.asStateFlow()

    fun toggleFavorite(styleId: String) {
        val current = _favoriteFontIds.value.toMutableSet()
        if (!current.add(styleId)) current.remove(styleId)
        _favoriteFontIds.value = current
    }

    fun recordRecentUse(styleId: String) {
        val updated = listOf(styleId) + _recentFontIds.value.filterNot { it == styleId }
        _recentFontIds.value = updated.take(24)
    }

    // Exact 50 real bundled Google Font families distributed to yield exact requested counts:
    // Sans Serif (10x10=100), Serif (4x10=40), Display (6x10=60), Handwriting (5x10=50),
    // Script (4x10=40), Bold & Heavy (5x10=50), Gaming & Esports (5x10=50),
    // Minimal & Modern (4x10=40), Retro & Vintage (3x10=30), Decorative (4x10=40) = 500 Total!
    private val baseSpecs: List<BaseFontSpec> = listOf(
        // 1. SANS_SERIF (10 fonts × 10 treatments = 100 styles)
        BaseFontSpec("inter", "Inter Studio", R.font.inter, FontStyleCategory.SANS_SERIF, isKhmer = false, "playfair_display", "Playfair Display"),
        BaseFontSpec("poppins", "Poppins", R.font.poppins, FontStyleCategory.SANS_SERIF, isKhmer = false, "lora", "Lora"),
        BaseFontSpec("montserrat", "Montserrat", R.font.montserrat, FontStyleCategory.SANS_SERIF, isKhmer = false, "merriweather", "Merriweather"),
        BaseFontSpec("plus_jakarta_sans", "Jakarta Sans", R.font.plus_jakarta_sans, FontStyleCategory.SANS_SERIF, isKhmer = false, "syne", "Syne Display"),
        BaseFontSpec("figtree", "Figtree", R.font.figtree, FontStyleCategory.SANS_SERIF, isKhmer = false, "cinzel", "Cinzel"),
        BaseFontSpec("rubik", "Rubik", R.font.rubik, FontStyleCategory.SANS_SERIF, isKhmer = false, "space_mono", "Space Mono"),
        BaseFontSpec("noto_sans_khmer", "Noto Sans Khmer", R.font.noto_sans_khmer, FontStyleCategory.SANS_SERIF, isKhmer = true, "moul", "Khmer Moul"),
        BaseFontSpec("kantumruy_pro", "Kantumruy Pro", R.font.kantumruy_pro, FontStyleCategory.SANS_SERIF, isKhmer = true, "koulen", "Khmer Koulen"),
        BaseFontSpec("battambang", "Khmer Battambang", R.font.battambang, FontStyleCategory.SANS_SERIF, isKhmer = true, "bayon", "Khmer Bayon"),
        BaseFontSpec("siemreap", "Khmer Siemreap", R.font.siemreap, FontStyleCategory.SANS_SERIF, isKhmer = true, "dangrek", "Khmer Dangrek"),

        // 2. SERIF (4 fonts × 10 treatments = 40 styles)
        BaseFontSpec("playfair_display", "Playfair Display", R.font.playfair_display, FontStyleCategory.SERIF, isKhmer = false, "inter", "Inter Studio"),
        BaseFontSpec("cinzel", "Cinzel Royale", R.font.cinzel, FontStyleCategory.SERIF, isKhmer = false, "montserrat", "Montserrat"),
        BaseFontSpec("merriweather", "Merriweather", R.font.merriweather, FontStyleCategory.SERIF, isKhmer = false, "plus_jakarta_sans", "Jakarta Sans"),
        BaseFontSpec("lora", "Lora Editorial", R.font.lora, FontStyleCategory.SERIF, isKhmer = false, "poppins", "Poppins"),

        // 3. DISPLAY (6 fonts × 10 treatments = 60 styles)
        BaseFontSpec("bebas_neue", "Bebas Neue", R.font.bebas_neue, FontStyleCategory.DISPLAY, isKhmer = false, "inter", "Inter Studio"),
        BaseFontSpec("abril_fatface", "Abril Fatface", R.font.abril_fatface, FontStyleCategory.DISPLAY, isKhmer = false, "raleway", "Raleway"),
        BaseFontSpec("syne", "Syne Display", R.font.syne, FontStyleCategory.DISPLAY, isKhmer = false, "space_grotesk", "Space Grotesk"),
        BaseFontSpec("fredoka", "Fredoka Pop", R.font.fredoka, FontStyleCategory.DISPLAY, isKhmer = false, "comfortaa", "Comfortaa"),
        BaseFontSpec("moul", "Khmer Moul", R.font.moul, FontStyleCategory.DISPLAY, isKhmer = true, "kantumruy_pro", "Kantumruy Pro"),
        BaseFontSpec("koulen", "Khmer Koulen", R.font.koulen, FontStyleCategory.DISPLAY, isKhmer = true, "noto_sans_khmer", "Noto Sans Khmer"),

        // 4. HANDWRITING (5 fonts × 10 treatments = 50 styles)
        BaseFontSpec("caveat", "Caveat Brush", R.font.caveat, FontStyleCategory.HANDWRITING, isKhmer = false, "montserrat", "Montserrat"),
        BaseFontSpec("permanent_marker", "Marker Street", R.font.permanent_marker, FontStyleCategory.HANDWRITING, isKhmer = false, "bebas_neue", "Bebas Neue"),
        BaseFontSpec("satisfy", "Satisfy Pen", R.font.satisfy, FontStyleCategory.HANDWRITING, isKhmer = false, "poppins", "Poppins"),
        BaseFontSpec("content", "Khmer Content", R.font.content, FontStyleCategory.HANDWRITING, isKhmer = true, "moul", "Khmer Moul"),
        BaseFontSpec("hanuman", "Khmer Hanuman", R.font.hanuman, FontStyleCategory.HANDWRITING, isKhmer = true, "koulen", "Khmer Koulen"),

        // 5. SCRIPT (4 fonts × 10 treatments = 40 styles)
        BaseFontSpec("pacifico", "Pacifico Wave", R.font.pacifico, FontStyleCategory.SCRIPT, isKhmer = false, "oswald", "Oswald"),
        BaseFontSpec("dancing_script", "Dancing Script", R.font.dancing_script, FontStyleCategory.SCRIPT, isKhmer = false, "playfair_display", "Playfair Display"),
        BaseFontSpec("great_vibes", "Great Vibes", R.font.great_vibes, FontStyleCategory.SCRIPT, isKhmer = false, "cinzel", "Cinzel Royale"),
        BaseFontSpec("lobster", "Lobster Studio", R.font.lobster, FontStyleCategory.SCRIPT, isKhmer = false, "inter", "Inter Studio"),

        // 6. BOLD & HEAVY (5 fonts × 10 treatments = 50 styles)
        BaseFontSpec("anton", "Anton Impact", R.font.anton, FontStyleCategory.BOLD, isKhmer = false, "inter", "Inter Studio"),
        BaseFontSpec("oswald", "Oswald Heavy", R.font.oswald, FontStyleCategory.BOLD, isKhmer = false, "lora", "Lora Editorial"),
        BaseFontSpec("bangers", "Bangers Comic", R.font.bangers, FontStyleCategory.BOLD, isKhmer = false, "rubik", "Rubik"),
        BaseFontSpec("bungee", "Bungee Block", R.font.bungee, FontStyleCategory.BOLD, isKhmer = false, "space_grotesk", "Space Grotesk"),
        BaseFontSpec("bayon", "Khmer Bayon", R.font.bayon, FontStyleCategory.BOLD, isKhmer = true, "battambang", "Khmer Battambang"),

        // 7. GAMING & ESPORTS (5 fonts × 10 treatments = 50 styles)
        BaseFontSpec("orbitron", "Orbitron Cyber", R.font.orbitron, FontStyleCategory.GAMING, isKhmer = false, "chakra_petch", "Chakra Mecha"),
        BaseFontSpec("russo_one", "Russo Esports", R.font.russo_one, FontStyleCategory.GAMING, isKhmer = false, "inter", "Inter Studio"),
        BaseFontSpec("chakra_petch", "Chakra Mecha", R.font.chakra_petch, FontStyleCategory.GAMING, isKhmer = false, "orbitron", "Orbitron Cyber"),
        BaseFontSpec("black_ops_one", "Black Ops Spec", R.font.black_ops_one, FontStyleCategory.GAMING, isKhmer = false, "teko", "Teko Arena"),
        BaseFontSpec("teko", "Teko Arena", R.font.teko, FontStyleCategory.GAMING, isKhmer = false, "russo_one", "Russo Esports"),

        // 8. MINIMAL & MODERN (4 fonts × 10 treatments = 40 styles)
        BaseFontSpec("outfit", "Mey Astra", R.font.outfit, FontStyleCategory.MODERN, isKhmer = false, "space_grotesk", "Space Grotesk"),
        BaseFontSpec("space_grotesk", "Space Grotesk", R.font.space_grotesk, FontStyleCategory.MODERN, isKhmer = false, "outfit", "Mey Astra"),
        BaseFontSpec("raleway", "Raleway Minimal", R.font.raleway, FontStyleCategory.MODERN, isKhmer = false, "playfair_display", "Playfair Display"),
        BaseFontSpec("comfortaa", "Comfortaa Round", R.font.comfortaa, FontStyleCategory.MODERN, isKhmer = false, "fredoka", "Fredoka Pop"),

        // 9. RETRO & VINTAGE (3 fonts × 10 treatments = 30 styles)
        BaseFontSpec("righteous", "Righteous 70s", R.font.righteous, FontStyleCategory.RETRO, isKhmer = false, "space_mono", "Space Mono"),
        BaseFontSpec("press_start_2p", "Pixel Arcade 2P", R.font.press_start_2p, FontStyleCategory.RETRO, isKhmer = false, "jetbrains_mono", "JetBrains Mono"),
        BaseFontSpec("space_mono", "Space Mono Tape", R.font.space_mono, FontStyleCategory.RETRO, isKhmer = false, "righteous", "Righteous 70s"),

        // 10. DECORATIVE (4 fonts × 10 treatments = 40 styles)
        BaseFontSpec("monoton", "Monoton Prism", R.font.monoton, FontStyleCategory.DECORATIVE, isKhmer = false, "outfit", "Mey Astra"),
        BaseFontSpec("jetbrains_mono", "JetBrains Code", R.font.jetbrains_mono, FontStyleCategory.DECORATIVE, isKhmer = false, "inter", "Inter Studio"),
        BaseFontSpec("dangrek", "Khmer Dangrek", R.font.dangrek, FontStyleCategory.DECORATIVE, isKhmer = true, "siemreap", "Khmer Siemreap"),
        BaseFontSpec("bokor", "Khmer Bokor", R.font.bokor, FontStyleCategory.DECORATIVE, isKhmer = true, "kantumruy_pro", "Kantumruy Pro")
    )

    // 10 distinct typographic treatments × 50 bundled fonts = 500 unique VideoFontStylePresets
    private val treatments: List<StyleTreatment> = listOf(
        StyleTreatment(
            code = "clean",
            suffix = "Clean",
            weight = 700,
            letterSpacing = 0.4f,
            textColor = 0xFFFFFFFF,
            bgColor = 0x00000000,
            shadowColor = 0xB3000000,
            shadowRadius = 6f
        ),
        StyleTreatment(
            code = "cinema",
            suffix = "Cinema Wide",
            weight = 600,
            allCaps = true,
            letterSpacing = 3.8f,
            textColor = 0xFFF7F4EA,
            bgColor = 0x00000000,
            shadowColor = 0xCC000000,
            shadowRadius = 8f
        ),
        StyleTreatment(
            code = "neon_cyan",
            suffix = "Neon Cyan",
            weight = 800,
            allCaps = true,
            letterSpacing = 1.4f,
            textColor = 0xFF2EEEDB,
            secondaryColor = 0xFF6B5BFF,
            bgColor = 0x33041A18,
            shadowColor = 0xEE2EEEDB,
            shadowRadius = 18f,
            glowColor = 0xFF2EEEDB,
            glowIntensity = 0.75f
        ),
        StyleTreatment(
            code = "neon_magenta",
            suffix = "Cyber Pink",
            weight = 800,
            italic = true,
            letterSpacing = 1.2f,
            textColor = 0xFFFF4DA6,
            secondaryColor = 0xFFFFD56B,
            bgColor = 0x331B0612,
            shadowColor = 0xEEFF4DA6,
            shadowRadius = 18f,
            glowColor = 0xFFFF4DA6,
            glowIntensity = 0.75f
        ),
        StyleTreatment(
            code = "gold_luxe",
            suffix = "Luxe Gold",
            weight = 700,
            allCaps = true,
            letterSpacing = 2.0f,
            textColor = 0xFFFFD56B,
            secondaryColor = 0xFFFF8F00,
            fillMode = TextFillMode.GRADIENT,
            bgColor = 0x55120E05,
            shadowColor = 0xCC7A5300,
            shadowRadius = 10f
        ),
        StyleTreatment(
            code = "dark_pill",
            suffix = "Dark Pill",
            weight = 700,
            letterSpacing = 0.6f,
            textColor = 0xFFFFFFFF,
            bgColor = 0xCC0D1017,
            shadowColor = 0x55000000,
            shadowRadius = 3f
        ),
        StyleTreatment(
            code = "frost_tag",
            suffix = "Frost Tag",
            weight = 800,
            allCaps = true,
            letterSpacing = 1.0f,
            textColor = 0xFF0E121B,
            bgColor = 0xEBF4F7FB,
            shadowColor = 0x33000000,
            shadowRadius = 2f
        ),
        StyleTreatment(
            code = "impact_yellow",
            suffix = "Hormozi Pop",
            weight = 900,
            allCaps = true,
            letterSpacing = 0.8f,
            textColor = 0xFFFFDF38,
            secondaryColor = 0xFF00E676,
            bgColor = 0x00000000,
            shadowColor = 0xFF000000,
            shadowRadius = 10f,
            outlineColor = 0xFF000000,
            outlineWidth = 3.5f,
            depth3d = 4f
        ),
        StyleTreatment(
            code = "editorial_italic",
            suffix = "Aura Gradient",
            weight = 600,
            italic = true,
            letterSpacing = 0.8f,
            textColor = 0xFFF2ECFF,
            secondaryColor = 0xFF9C7BFF,
            fillMode = TextFillMode.GRADIENT,
            bgColor = 0x441B1230,
            shadowColor = 0x997C5CFF,
            shadowRadius = 10f
        ),
        StyleTreatment(
            code = "retro_ember",
            suffix = "3D Extrude",
            weight = 800,
            letterSpacing = 1.1f,
            textColor = 0xFFFF7A45,
            secondaryColor = 0xFFFF2A6D,
            fillMode = TextFillMode.GRADIENT,
            bgColor = 0x661C0A04,
            shadowColor = 0xDDFF3D5E,
            shadowRadius = 12f,
            outlineColor = 0xFF1A0702,
            outlineWidth = 2f,
            depth3d = 6f
        )
    )

    private val fontFamiliesByKey: Map<String, FontFamily> by lazy {
        baseSpecs.associate { spec ->
            spec.key to FontFamily(Font(spec.resId, FontWeight.Normal))
        }
    }

    /** Exact 500 curated font styles (50 bundled Google Font families × 10 style treatments). */
    val allStyles: List<VideoFontStylePreset> by lazy {
        val list = ArrayList<VideoFontStylePreset>(baseSpecs.size * treatments.size)
        var rankCounter = 1
        baseSpecs.forEachIndexed { baseIndex, base ->
            treatments.forEachIndexed { trIndex, tr ->
                list.add(
                    VideoFontStylePreset(
                        id = "${base.key}_${tr.code}",
                        name = "${base.label} ${tr.suffix}",
                        familyLabel = base.label,
                        fontKey = base.key,
                        category = base.primaryCategory,
                        isKhmer = base.isKhmer,
                        popularityRank = rankCounter++,
                        releaseOrder = (baseSpecs.size - baseIndex) * 10 + (10 - trIndex),
                        pairingFontKey = base.pairingKey,
                        pairingLabel = base.pairingLabel,
                        fontWeight = tr.weight,
                        isItalic = tr.italic,
                        isAllCaps = tr.allCaps,
                        letterSpacing = tr.letterSpacing,
                        textColor = tr.textColor,
                        secondaryColor = tr.secondaryColor,
                        fillMode = tr.fillMode,
                        backgroundColor = tr.bgColor,
                        shadowColor = tr.shadowColor,
                        shadowRadius = tr.shadowRadius,
                        outlineColor = tr.outlineColor,
                        outlineWidth = tr.outlineWidth,
                        glowColor = tr.glowColor,
                        glowIntensity = tr.glowIntensity,
                        depth3d = tr.depth3d
                    )
                )
            }
        }
        list
    }

    fun getCategoryCount(category: FontStyleCategory, importedCount: Int = 0): Int = when (category) {
        FontStyleCategory.ALL -> allStyles.size
        FontStyleCategory.FAVORITES -> _favoriteFontIds.value.size
        FontStyleCategory.RECENT -> _recentFontIds.value.size
        FontStyleCategory.KHMER -> allStyles.count { it.isKhmer }
        FontStyleCategory.ENGLISH -> allStyles.count { !it.isKhmer }
        FontStyleCategory.IMPORTED -> importedCount
        else -> allStyles.count { it.category == category }
    }

    fun getFontFamilyByKey(fontKey: String): FontFamily {
        fontFamiliesByKey[fontKey]?.let { return it }
        return when (fontKey.lowercase()) {
            "serif" -> FontFamily.Serif
            "mono", "monospace" -> FontFamily.Monospace
            "cursive" -> FontFamily.Cursive
            else -> FontFamily.SansSerif
        }
    }

    fun isKhmerFontKey(fontKey: String): Boolean =
        baseSpecs.any { it.key == fontKey && it.isKhmer }

    fun getRecommendedPairingFor(fontKey: String): Pair<String, String> {
        val spec = baseSpecs.firstOrNull { it.key == fontKey }
        return if (spec != null) {
            spec.pairingKey to spec.pairingLabel
        } else {
            "inter" to "Inter Studio"
        }
    }

    private val androidTypefaceCache = ConcurrentHashMap<String, Typeface>()

    fun resolveComposeFontFamily(textData: TextClipData): FontFamily {
        if (!textData.customFontPath.isNullOrBlank()) {
            CustomFontRepository.getComposeFontFamily(textData.customFontPath)?.let { return it }
        }
        // If text contains Khmer Unicode characters (\u1780..\u17FF) and the currently selected font
        // is an English-only font without customFontPath, still return the requested FontFamily
        // (Android's system fallback or explicit Khmer selection handles glyph rendering).
        return getFontFamilyByKey(textData.fontFamily)
    }

    /**
     * Resolves an Android [Typeface] for Canvas-based export compositing using the exact same
     * bundled .ttf resources and user-imported fonts as the Compose preview.
     */
    fun resolveAndroidTypeface(
        context: Context,
        textData: TextClipData,
        boldOverride: Boolean = false
    ): Typeface {
        val base = when {
            !textData.customFontPath.isNullOrBlank() -> {
                CustomFontRepository.getAndroidTypeface(textData.customFontPath)
                    ?: resolveBundledTypeface(context, textData.fontFamily)
            }
            else -> resolveBundledTypeface(context, textData.fontFamily)
        }

        val targetWeight = if (boldOverride) 900 else textData.fontWeight.coerceIn(100, 900)
        val wantBold = targetWeight >= 650
        val wantItalic = textData.isItalic

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { Typeface.create(base, targetWeight, wantItalic) }.getOrElse {
                applyLegacyStyle(base, wantBold, wantItalic)
            }
        } else {
            applyLegacyStyle(base, wantBold, wantItalic)
        }
    }

    private fun resolveBundledTypeface(context: Context, fontKey: String): Typeface {
        val normalizedKey = fontKey.trim()
        androidTypefaceCache[normalizedKey]?.let { return it }
        val spec = baseSpecs.firstOrNull { it.key == normalizedKey }
        if (spec != null) {
            val loaded = runCatching { ResourcesCompat.getFont(context, spec.resId) }.getOrNull()
            if (loaded != null) {
                androidTypefaceCache[normalizedKey] = loaded
                return loaded
            }
        }
        return when (normalizedKey.lowercase()) {
            "serif" -> Typeface.SERIF
            "mono", "monospace" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
    }

    private fun applyLegacyStyle(base: Typeface, bold: Boolean, italic: Boolean): Typeface {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return if (style == Typeface.NORMAL) base else Typeface.create(base, style)
    }

    /** 50 pure base font families (11 Khmer + 39 English) without duplicate style treatments. */
    val uniqueFontFamilies: List<VideoFontStylePreset> by lazy {
        allStyles.filter { it.id.endsWith("_clean") }
    }

    fun applyFontFamilyOnlyTo(current: TextClipData, preset: VideoFontStylePreset): TextClipData {
        recordRecentUse(preset.id)
        return current.copy(
            fontFamily = preset.fontKey,
            fontStyleId = preset.id,
            customFontPath = null
        )
    }

    fun applyPresetTo(current: TextClipData, preset: VideoFontStylePreset): TextClipData {
        recordRecentUse(preset.id)
        return current.copy(
            fontFamily = preset.fontKey,
            fontStyleId = preset.id,
            customFontPath = null,
            fontWeight = preset.fontWeight,
            isItalic = preset.isItalic,
            isAllCaps = preset.isAllCaps,
            letterSpacing = preset.letterSpacing,
            color = preset.textColor,
            secondaryColor = preset.secondaryColor,
            fillMode = preset.fillMode,
            backgroundColor = preset.backgroundColor,
            shadowColor = preset.shadowColor,
            shadowRadius = preset.shadowRadius,
            outlineColor = preset.outlineColor,
            outlineWidth = preset.outlineWidth,
            glowColor = preset.glowColor,
            glowIntensity = preset.glowIntensity,
            depth3d = preset.depth3d
        )
    }

    fun applyImportedFontTo(current: TextClipData, imported: ImportedFont): TextClipData =
        current.copy(
            fontFamily = imported.displayName,
            fontStyleId = imported.id,
            customFontPath = imported.filePath
        )
}
