package com.geoproof.pro.frames

import com.geoproof.pro.frames.DynamicField.DATE
import com.geoproof.pro.frames.DynamicField.DEPARTMENT
import com.geoproof.pro.frames.DynamicField.EVENT
import com.geoproof.pro.frames.DynamicField.LATITUDE
import com.geoproof.pro.frames.DynamicField.LOCATION
import com.geoproof.pro.frames.DynamicField.LOGO
import com.geoproof.pro.frames.DynamicField.LONGITUDE
import com.geoproof.pro.frames.DynamicField.ORGANIZATION
import com.geoproof.pro.frames.DynamicField.PROJECT
import com.geoproof.pro.frames.DynamicField.REFERENCE
import com.geoproof.pro.frames.DynamicField.REMARKS
import com.geoproof.pro.frames.DynamicField.TIME
import com.geoproof.pro.frames.DynamicField.USER_NAME

enum class PainterKind { BANNER_BOTTOM, GLASS_BAR, HEADER_FOOTER, INSPECTION_PANEL, HAZARD, CERTIFICATE, POLAROID, FILM, SOCIAL_CARD, RESEARCH_PLATE, CORNER_BRACKETS, BLUEPRINT, RIBBON, CLASSIC_MAT }

data class Palette(val primary: Int, val secondary: Int, val accent: Int, val text: Int, val muted: Int)

data class BuiltInFrame(
    val key: String,
    val name: String,
    val category: FrameCategory,
    val painter: PainterKind,
    val palette: Palette,
    val title: String,
    val fields: List<DynamicField>,
    val preferredAspect: AspectChoice = AspectChoice.ORIGINAL,
)

private fun c(v: Long) = v.toInt()

/** 25 original frames designed for GeoProof Pro. No third-party logos or artwork. */
object BuiltInFrames {
    private val navy = Palette(c(0xFF0B2545), c(0xFFFFFFFF), c(0xFF2EC4B6), c(0xFFFFFFFF), c(0xFFB9C7D8))
    private val charcoal = Palette(c(0xFF1F2933), c(0xFFFFFFFF), c(0xFF2EC4B6), c(0xFFFFFFFF), c(0xFFB0B8C0))

    val all: List<BuiltInFrame> = listOf(
        BuiltInFrame("corporate_navy", "Corporate Banner", FrameCategory.CORPORATE, PainterKind.BANNER_BOTTOM, navy, "", listOf(LOGO, ORGANIZATION, PROJECT, DATE, LOCATION)),
        BuiltInFrame("corporate_glass", "Corporate Glass Bar", FrameCategory.CORPORATE, PainterKind.GLASS_BAR, charcoal, "", listOf(LOGO, ORGANIZATION, DEPARTMENT, DATE, TIME, LOCATION)),
        BuiltInFrame("edu_institute", "Institute Header", FrameCategory.EDUCATION, PainterKind.HEADER_FOOTER,
            Palette(c(0xFF14213D), c(0xFFFFFFFF), c(0xFFFCA311), c(0xFFFFFFFF), c(0xFF5C677D)), "", listOf(LOGO, ORGANIZATION, DEPARTMENT, EVENT, DATE, LOCATION), AspectChoice.PORTRAIT_4_5),
        BuiltInFrame("edu_academic", "Academic Mat", FrameCategory.EDUCATION, PainterKind.CLASSIC_MAT,
            Palette(c(0xFF6D1A36), c(0xFFF7F2EA), c(0xFFC9A227), c(0xFF6D1A36), c(0xFF8A7F72)), "", listOf(ORGANIZATION, EVENT, DATE)),
        BuiltInFrame("ind_inspection", "Inspection Report", FrameCategory.INDUSTRIAL, PainterKind.INSPECTION_PANEL,
            Palette(c(0xFFE8710A), c(0xFFFFFFFF), c(0xFF22262B), c(0xFF22262B), c(0xFF6B7280)), "INSPECTION REPORT", listOf(LOGO, PROJECT, REFERENCE, DATE, TIME, LOCATION, LATITUDE, LONGITUDE, USER_NAME, REMARKS)),
        BuiltInFrame("ind_plant_bar", "Plant Inspection Bar", FrameCategory.INDUSTRIAL, PainterKind.GLASS_BAR,
            Palette(c(0xFF263238), c(0xFFFFFFFF), c(0xFFFF9800), c(0xFFFFFFFF), c(0xFFCFD8DC)), "", listOf(REFERENCE, PROJECT, DATE, TIME, LATITUDE, LONGITUDE, REMARKS)),
        BuiltInFrame("con_hazard", "Site Hazard Border", FrameCategory.CONSTRUCTION, PainterKind.HAZARD,
            Palette(c(0xFF111111), c(0xFF111111), c(0xFFFFC107), c(0xFFFFC107), c(0xFFFFFFFF)), "CONSTRUCTION SITE", listOf(PROJECT, DATE, LOCATION)),
        BuiltInFrame("con_progress", "Site Progress Panel", FrameCategory.CONSTRUCTION, PainterKind.INSPECTION_PANEL,
            Palette(c(0xFFFFC107), c(0xFFFFFFFF), c(0xFF111111), c(0xFF111111), c(0xFF5F6368)), "SITE PROGRESS", listOf(LOGO, PROJECT, REFERENCE, DATE, TIME, LOCATION, USER_NAME, REMARKS)),
        BuiltInFrame("eng_blueprint", "Blueprint Title Block", FrameCategory.ENGINEERING, PainterKind.BLUEPRINT,
            Palette(c(0xFF163A5F), c(0xFFFFFFFF), c(0xFF8EC5FF), c(0xFFFFFFFF), c(0xFFB3CDE8)), "SITE PHOTOGRAPH", listOf(LOGO, PROJECT, USER_NAME, DATE, REFERENCE, LOCATION), AspectChoice.LANDSCAPE_4_3),
        BuiltInFrame("eng_brackets", "Engineering Brackets", FrameCategory.ENGINEERING, PainterKind.CORNER_BRACKETS, navy, "", listOf(PROJECT, DATE, TIME, LATITUDE, LONGITUDE)),
        BuiltInFrame("res_plate", "Specimen Plate", FrameCategory.RESEARCH, PainterKind.RESEARCH_PLATE,
            Palette(c(0xFF1F2933), c(0xFFFFFFFF), c(0xFF1B998B), c(0xFF1F2933), c(0xFF6B7785)), "SAMPLE RECORD", listOf(REFERENCE, PROJECT, DATE, TIME, LATITUDE, LONGITUDE, USER_NAME, REMARKS)),
        BuiltInFrame("res_lab", "Lab Record", FrameCategory.RESEARCH, PainterKind.HEADER_FOOTER,
            Palette(c(0xFF1B5E20), c(0xFFFFFFFF), c(0xFF81C784), c(0xFFFFFFFF), c(0xFF4E5D52)), "", listOf(LOGO, ORGANIZATION, DEPARTMENT, PROJECT, DATE, REFERENCE)),
        BuiltInFrame("ws_training", "Training Session", FrameCategory.WORKSHOP, PainterKind.HEADER_FOOTER,
            Palette(c(0xFF0B2545), c(0xFFFFFFFF), c(0xFF2EC4B6), c(0xFFFFFFFF), c(0xFF55657A)), "", listOf(LOGO, ORGANIZATION, EVENT, DATE, LOCATION)),
        BuiltInFrame("ws_banner", "Workshop Banner", FrameCategory.WORKSHOP, PainterKind.BANNER_BOTTOM,
            Palette(c(0xFF283593), c(0xFFFFFFFF), c(0xFFFFCA28), c(0xFFFFFFFF), c(0xFFC5CAE9)), "", listOf(LOGO, EVENT, ORGANIZATION, DATE, LOCATION)),
        BuiltInFrame("evt_ribbon", "Event Ribbon", FrameCategory.EVENT, PainterKind.RIBBON,
            Palette(c(0xFFB71C1C), c(0xFFFFFFFF), c(0xFFFFD54F), c(0xFFFFFFFF), c(0xFFFFCDD2)), "", listOf(EVENT, ORGANIZATION, DATE)),
        BuiltInFrame("evt_highlights", "Event Highlights", FrameCategory.EVENT, PainterKind.BANNER_BOTTOM,
            Palette(c(0xFF1F2933), c(0xFFFFFFFF), c(0xFFD4AF37), c(0xFFFFFFFF), c(0xFFC8C8C8)), "", listOf(LOGO, EVENT, ORGANIZATION, DATE, LOCATION)),
        BuiltInFrame("cert_gold", "Certificate Gold", FrameCategory.CERTIFICATE, PainterKind.CERTIFICATE,
            Palette(c(0xFF0B2545), c(0xFFFBF7EC), c(0xFFC9A227), c(0xFF0B2545), c(0xFF6B6250)), "CERTIFICATE OF ACHIEVEMENT", listOf(LOGO, USER_NAME, EVENT, ORGANIZATION, DATE), AspectChoice.LANDSCAPE_4_3),
        BuiltInFrame("cert_classic", "Achievement Classic", FrameCategory.CERTIFICATE, PainterKind.CERTIFICATE,
            Palette(c(0xFF1A3A5F), c(0xFFFFFFFF), c(0xFF1A3A5F), c(0xFF1A3A5F), c(0xFF5F6B7A)), "CERTIFICATE OF PARTICIPATION", listOf(LOGO, USER_NAME, EVENT, ORGANIZATION, DATE), AspectChoice.LANDSCAPE_4_3),
        BuiltInFrame("min_white", "Clean White", FrameCategory.MINIMAL, PainterKind.CLASSIC_MAT,
            Palette(c(0xFF1F2933), c(0xFFFFFFFF), c(0xFFDDE2E8), c(0xFF1F2933), c(0xFF8A94A0)), "", listOf(DATE)),
        BuiltInFrame("min_charcoal", "Charcoal Matte", FrameCategory.MINIMAL, PainterKind.CLASSIC_MAT,
            Palette(c(0xFFFFFFFF), c(0xFF2B2D31), c(0xFF4A4D52), c(0xFFFFFFFF), c(0xFFA0A4AA)), "", listOf(DATE, LOCATION)),
        BuiltInFrame("min_corners", "Minimal Corners", FrameCategory.MINIMAL, PainterKind.CORNER_BRACKETS,
            Palette(c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFE0E0E0)), "", listOf(DATE)),
        BuiltInFrame("soc_post", "Post Card", FrameCategory.SOCIAL, PainterKind.SOCIAL_CARD,
            Palette(c(0xFF0B2545), c(0xFFFFFFFF), c(0xFF2EC4B6), c(0xFFFFFFFF), c(0xFFB9C7D8)), "", listOf(LOGO, ORGANIZATION, EVENT, LOCATION, DATE), AspectChoice.PORTRAIT_4_5),
        BuiltInFrame("soc_story", "Story Card", FrameCategory.SOCIAL, PainterKind.SOCIAL_CARD,
            Palette(c(0xFF1F2933), c(0xFFFFFFFF), c(0xFFFF7A59), c(0xFFFFFFFF), c(0xFFCED4DA)), "", listOf(LOGO, EVENT, ORGANIZATION, LOCATION, DATE), AspectChoice.STORY_9_16),
        BuiltInFrame("photo_instant", "Instant Print", FrameCategory.PHOTOGRAPHY, PainterKind.POLAROID,
            Palette(c(0xFF333333), c(0xFFFDFCF8), c(0xFFE0DDD5), c(0xFF333333), c(0xFF8C8C8C)), "", listOf(REMARKS, DATE), AspectChoice.SQUARE),
        BuiltInFrame("photo_film", "Film Strip", FrameCategory.PHOTOGRAPHY, PainterKind.FILM,
            Palette(c(0xFF0E0E0E), c(0xFF0E0E0E), c(0xFFF2A541), c(0xFFF2A541), c(0xFF9E9E9E)), "", listOf(REFERENCE, DATE), AspectChoice.LANDSCAPE_3_2),
    )

    private val byKey = all.associateBy { it.key }

    fun get(key: String): BuiltInFrame? = byKey[key]

    fun byCategory(): Map<FrameCategory, List<BuiltInFrame>> = all.groupBy { it.category }
}
