package com.geoproof.pro.frames

import kotlinx.serialization.Serializable

@Serializable
enum class FrameCategory(val label: String) {
    CORPORATE("Corporate"), EDUCATION("Educational institute"), INDUSTRIAL("Industrial inspection"),
    CONSTRUCTION("Construction site"), ENGINEERING("Engineering project"), RESEARCH("Research documentation"),
    WORKSHOP("Workshop & training"), EVENT("Event photography"), CERTIFICATE("Certificate & achievement"),
    MINIMAL("Minimal professional"), SOCIAL("Social media"), PHOTOGRAPHY("Photography"), CUSTOM("My frames"),
}

@Serializable
enum class DynamicField(val label: String) {
    ORGANIZATION("Organization name"), LOGO("Organization logo"), EVENT("Event name"), PROJECT("Project name"),
    DEPARTMENT("Department"), USER_NAME("User name"), DATE("Date"), TIME("Time"), LOCATION("Location"),
    LATITUDE("Latitude"), LONGITUDE("Longitude"), REMARKS("Remarks"), REFERENCE("Photo reference no."),
}

@Serializable
enum class AspectChoice(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null), SQUARE("1:1", 1f), PORTRAIT_4_5("4:5", 0.8f), PORTRAIT_3_4("3:4", 0.75f),
    PORTRAIT_2_3("2:3", 2f / 3f), STORY_9_16("9:16", 9f / 16f), LANDSCAPE_4_3("4:3", 4f / 3f),
    LANDSCAPE_3_2("3:2", 1.5f), LANDSCAPE_16_9("16:9", 16f / 9f),
}

/** Offsets are fractions of the canvas size; rotation in degrees. */
@Serializable
data class LayerTransform(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
)

@Serializable enum class CustomFrameMode(val label: String) { OVERLAY("Overlay (transparent frame on top)"), BACKGROUND("Background (photo placed on top)") }

@Serializable
enum class Anchor(val label: String) {
    TOP_LEFT("Top left"), TOP_CENTER("Top centre"), TOP_RIGHT("Top right"), CENTER("Centre"),
    BOTTOM_LEFT("Bottom left"), BOTTOM_CENTER("Bottom centre"), BOTTOM_RIGHT("Bottom right"),
}

@Serializable
data class TextBlockConfig(
    val enabled: Boolean = false,
    val anchor: Anchor = Anchor.BOTTOM_LEFT,
    val transform: LayerTransform = LayerTransform(),
    val color: Long = 0xFFFFFFFF,
    val background: Boolean = true,
    val backgroundColor: Long = 0xA0000000,
    val fields: List<DynamicField> = listOf(DynamicField.DATE, DynamicField.TIME, DynamicField.LOCATION),
)

@Serializable
data class LogoConfig(
    val enabled: Boolean = false,
    /** Absolute path of a logo picked for this document; null uses project / profile logo. */
    val path: String? = null,
    val anchor: Anchor = Anchor.TOP_RIGHT,
    val transform: LayerTransform = LayerTransform(),
    val sizeFraction: Float = 0.16f,
)

@Serializable enum class WatermarkMode(val label: String) { NONE("None"), TEXT("Text"), LOGO("Logo") }

@Serializable
data class WatermarkConfig(
    val mode: WatermarkMode = WatermarkMode.NONE,
    val text: String = "",
    val anchor: Anchor = Anchor.CENTER,
    val tiled: Boolean = false,
    val opacity: Float = 0.25f,
    val sizeFraction: Float = 0.08f,
    val rotation: Float = -30f,
    val color: Long = 0xFFFFFFFF,
    val transform: LayerTransform = LayerTransform(),
)

@Serializable
data class FieldValues(
    val organization: String? = null,
    val event: String? = null,
    val project: String? = null,
    val department: String? = null,
    val userName: String? = null,
    val remarks: String? = null,
    val location: String? = null,
)

/**
 * Everything describing a framed composition except the photo itself. Saved as a
 * reusable template (FrameTemplateEntity.configJson) and used by the live camera.
 */
@Serializable
data class FrameDocument(
    /** "builtin:<key>", "custom:<id>" or "none". */
    val frameKey: String = "builtin:corporate_navy",
    val aspect: AspectChoice = AspectChoice.ORIGINAL,
    val customMode: CustomFrameMode = CustomFrameMode.OVERLAY,
    val frameTransform: LayerTransform = LayerTransform(),
    val photoTransform: LayerTransform = LayerTransform(),
    val borderScale: Float = 1f,
    val backgroundColor: Long = 0xFFFFFFFF,
    val accentOverride: Long? = null,
    val titleOverride: String? = null,
    val showFrameFields: Boolean = true,
    val frameFields: List<DynamicField>? = null,
    val values: FieldValues = FieldValues(),
    val textBlock: TextBlockConfig = TextBlockConfig(),
    val logo: LogoConfig = LogoConfig(),
    val watermark: WatermarkConfig = WatermarkConfig(),
) {
    val isBuiltIn get() = frameKey.startsWith("builtin:")
    val isCustom get() = frameKey.startsWith("custom:")
    val builtInKey get() = frameKey.removePrefix("builtin:")
    val customId get() = frameKey.removePrefix("custom:").toLongOrNull()
}
