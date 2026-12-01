package com.auriscut.app.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.auriscut.app.R
import com.auriscut.app.data.model.TextClipData
import com.auriscut.app.data.repository.CustomFontRepository
import com.auriscut.app.data.repository.ImportedFont

enum class FontStyleCategory(val label: String) {
    ALL("All"),
    IMPORTED("Imported"),
    MODERN("Modern"),
    CINEMATIC("Cinematic"),
    BOLD("Bold"),
    SCRIPT("Script"),
    SERIF("Serif"),
    NEON("Neon"),
    RETRO("Retro"),
    MONO("Mono"),
    KHMER("Khmer")
}

data class VideoFontStylePreset(
    val id: String,
    val name: String,
    val familyLabel: String,
    val fontKey: String,
    val category: FontStyleCategory,
    val fontWeight: Int = 700,
    val isItalic: Boolean = false,
    val isAllCaps: Boolean = false,
    val letterSpacing: Float = 0f,
    val textColor: Long = 0xFFFFFFFF,
    val backgroundColor: Long = 0x00000000,
    val shadowColor: Long = 0x99000000,
    val shadowRadius: Float = 4f,
    val outlineColor: Long = 0xFF000000,
    val outlineWidth: Float = 0f
)

private data class BaseFontSpec(
    val key: String,
    val label: String,
    val resId: Int,
    val primaryCategory: FontStyleCategory
)

private data class StyleTreatment(
    val code: String,
    val suffix: String,
    val categoryOverride: FontStyleCategory? = null,
    val weight: Int = 700,
    val italic: Boolean = false,
    val allCaps: Boolean = false,
    val letterSpacing: Float = 0f,
    val textColor: Long = 0xFFFFFFFF,
    val bgColor: Long = 0x00000000,
    val shadowColor: Long = 0xAA000000,
    val shadowRadius: Float = 4f,
    val outlineColor: Long = 0xFF000000,
    val outlineWidth: Float = 0f
)

/**
 * 200 curated video typography styles backed by 20 real locally bundled Google Fonts (.ttf)
 * plus seamless resolution of user-imported .ttf/.otf fonts from CustomFontRepository.
 */
object VideoFontCatalog {

    private val baseSpecs: List<BaseFontSpec> = listOf(
        BaseFontSpec("bebas_neue", "Bebas Neue", R.font.bebas_neue, FontStyleCategory.CINEMATIC),
        BaseFontSpec("oswald", "Oswald", R.font.oswald, FontStyleCategory.CINEMATIC),
        BaseFontSpec("montserrat", "Montserrat", R.font.montserrat, FontStyleCategory.MODERN),
        BaseFontSpec("poppins", "Poppins", R.font.poppins, FontStyleCategory.MODERN),
        BaseFontSpec("comfortaa", "Comfortaa", R.font.comfortaa, FontStyleCategory.MODERN),
        BaseFontSpec("playfair_display", "Playfair", R.font.playfair_display, FontStyleCategory.SERIF),
        BaseFontSpec("cinzel", "Cinzel", R.font.cinzel, FontStyleCategory.SERIF),
        BaseFontSpec("abril_fatface", "Abril", R.font.abril_fatface, FontStyleCategory.SERIF),
        BaseFontSpec("anton", "Anton", R.font.anton, FontStyleCategory.BOLD),
        BaseFontSpec("bangers", "Bangers", R.font.bangers, FontStyleCategory.BOLD),
        BaseFontSpec("permanent_marker", "Marker", R.font.permanent_marker, FontStyleCategory.BOLD),
        BaseFontSpec("pacifico", "Pacifico", R.font.pacifico, FontStyleCategory.SCRIPT),
        BaseFontSpec("dancing_script", "Dancing", R.font.dancing_script, FontStyleCategory.SCRIPT),
        BaseFontSpec("caveat", "Caveat", R.font.caveat, FontStyleCategory.SCRIPT),
        BaseFontSpec("lobster", "Lobster", R.font.lobster, FontStyleCategory.RETRO),
        BaseFontSpec("righteous", "Righteous", R.font.righteous, FontStyleCategory.RETRO),
        BaseFontSpec("press_start_2p", "Pixel 2P", R.font.press_start_2p, FontStyleCategory.RETRO),
        BaseFontSpec("orbitron", "Orbitron", R.font.orbitron, FontStyleCategory.NEON),
        BaseFontSpec("space_mono", "Space Mono", R.font.space_mono, FontStyleCategory.MONO),
        BaseFontSpec("noto_sans_khmer", "Khmer Studio", R.font.noto_sans_khmer, FontStyleCategory.KHMER)
    )

    // 10 distinct typographic treatments × 20 bundled fonts = 200 unique VideoFontStylePresets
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
            categoryOverride = FontStyleCategory.CINEMATIC,
            weight = 600,
            allCaps = true,
            letterSpacing = 4.2f,
            textColor = 0xFFF7F4EA,
            bgColor = 0x00000000,
            shadowColor = 0xCC000000,
            shadowRadius = 8f
        ),
        StyleTreatment(
            code = "neon_cyan",
            suffix = "Neon Cyan",
            categoryOverride = FontStyleCategory.NEON,
            weight = 800,
            allCaps = true,
            letterSpacing = 1.6f,
            textColor = 0xFF2EEEDB,
            bgColor = 0x33041A18,
            shadowColor = 0xEE2EEEDB,
            shadowRadius = 18f
        ),
        StyleTreatment(
            code = "neon_magenta",
            suffix = "Cyber Pink",
            categoryOverride = FontStyleCategory.NEON,
            weight = 800,
            italic = true,
            letterSpacing = 1.2f,
            textColor = 0xFFFF4DA6,
            bgColor = 0x331B0612,
            shadowColor = 0xEEFF4DA6,
            shadowRadius = 18f
        ),
        StyleTreatment(
            code = "gold_luxe",
            suffix = "Luxe Gold",
            categoryOverride = FontStyleCategory.SERIF,
            weight = 700,
            allCaps = true,
            letterSpacing = 2.4f,
            textColor = 0xFFFFD56B,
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
            categoryOverride = FontStyleCategory.MODERN,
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
            suffix = "Reel Pop",
            categoryOverride = FontStyleCategory.BOLD,
            weight = 900,
            allCaps = true,
            letterSpacing = 0.8f,
            textColor = 0xFFFFDF38,
            bgColor = 0x00000000,
            shadowColor = 0xFF000000,
            shadowRadius = 10f,
            outlineColor = 0xFF000000,
            outlineWidth = 3f
        ),
        StyleTreatment(
            code = "editorial_italic",
            suffix = "Italic",
            weight = 500,
            italic = true,
            letterSpacing = 0.8f,
            textColor = 0xFFF2ECFF,
            bgColor = 0x441B1230,
            shadowColor = 0x997C5CFF,
            shadowRadius = 10f
        ),
        StyleTreatment(
            code = "retro_ember",
            suffix = "Sunset",
            categoryOverride = FontStyleCategory.RETRO,
            weight = 800,
            letterSpacing = 1.1f,
            textColor = 0xFFFF7A45,
            bgColor = 0x661C0A04,
            shadowColor = 0xDDFF3D5E,
            shadowRadius = 12f
        )
    )

    private val fontFamiliesByKey: Map<String, FontFamily> by lazy {
        baseSpecs.associate { spec ->
            spec.key to FontFamily(Font(spec.resId, FontWeight.Normal))
        }
    }

    /** Exact 200 curated font styles (20 bundled Google Font families × 10 style treatments). */
    val allStyles: List<VideoFontStylePreset> by lazy {
        val list = ArrayList<VideoFontStylePreset>(baseSpecs.size * treatments.size)
        baseSpecs.forEach { base ->
            treatments.forEach { tr ->
                // Preserve Khmer category for all Khmer variants so Khmer users find all 10 Khmer styles easily
                val effectiveCategory = if (base.primaryCategory == FontStyleCategory.KHMER) {
                    FontStyleCategory.KHMER
                } else {
                    tr.categoryOverride ?: base.primaryCategory
                }
                list.add(
                    VideoFontStylePreset(
                        id = "${base.key}_${tr.code}",
                        name = "${base.label} ${tr.suffix}",
                        familyLabel = base.label,
                        fontKey = base.key,
                        category = effectiveCategory,
                        fontWeight = tr.weight,
                        isItalic = tr.italic,
                        isAllCaps = tr.allCaps,
                        letterSpacing = tr.letterSpacing,
                        textColor = tr.textColor,
                        backgroundColor = tr.bgColor,
                        shadowColor = tr.shadowColor,
                        shadowRadius = tr.shadowRadius,
                        outlineColor = tr.outlineColor,
                        outlineWidth = tr.outlineWidth
                    )
                )
            }
        }
        list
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

    fun resolveComposeFontFamily(textData: TextClipData): FontFamily {
        if (!textData.customFontPath.isNullOrBlank()) {
            CustomFontRepository.getComposeFontFamily(textData.customFontPath)?.let { return it }
        }
        return getFontFamilyByKey(textData.fontFamily)
    }

    fun applyPresetTo(current: TextClipData, preset: VideoFontStylePreset): TextClipData =
        current.copy(
            fontFamily = preset.fontKey,
            fontStyleId = preset.id,
            customFontPath = null,
            fontWeight = preset.fontWeight,
            isItalic = preset.isItalic,
            isAllCaps = preset.isAllCaps,
            letterSpacing = preset.letterSpacing,
            color = preset.textColor,
            backgroundColor = preset.backgroundColor,
            shadowColor = preset.shadowColor,
            shadowRadius = preset.shadowRadius,
            outlineColor = preset.outlineColor,
            outlineWidth = preset.outlineWidth
        )

    fun applyImportedFontTo(current: TextClipData, imported: ImportedFont): TextClipData =
        current.copy(
            fontFamily = imported.displayName,
            fontStyleId = imported.id,
            customFontPath = imported.filePath
        )
}
