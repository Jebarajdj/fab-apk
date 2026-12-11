package com.fabclaimer.android.network

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class CategoryChip(val key: String, val label: String)

object CategoryClassifier {
    val ALL_CATEGORIES = listOf(
        CategoryChip("3d", "3D"),
        CategoryChip("materials", "Mats"),
        CategoryChip("sprites", "Sprites"),
        CategoryChip("hdri", "HDRI"),
        CategoryChip("animations", "Anim"),
        CategoryChip("audio", "Audio"),
        CategoryChip("vfx", "VFX"),
        CategoryChip("ui", "UI"),
        CategoryChip("systems", "Sys"),
        CategoryChip("templates", "Tmpl"),
        CategoryChip("plugins", "Plug"),
        CategoryChip("tutorials", "Tuts")
    )

    private val SLUG_MAP = mapOf(
        "3d-model" to "3d", "3d-models" to "3d", "3d" to "3d",
        "material" to "materials", "materials" to "materials", "materials-and-textures" to "materials",
        "2d-asset" to "sprites", "2d-assets" to "sprites", "sprites-and-flipbooks" to "sprites", "sprites" to "sprites",
        "hdri" to "hdri",
        "animation" to "animations", "animations" to "animations",
        "audio" to "audio", "sound" to "audio", "music" to "audio",
        "vfx" to "vfx", "visual-effects" to "vfx",
        "ui" to "ui", "user-interface" to "ui",
        "game-system" to "systems", "game-systems" to "systems",
        "game-template" to "templates", "game-templates" to "templates",
        "tool-and-plugin" to "plugins", "tools-and-plugins" to "plugins", "plugin" to "plugins",
        "tutorial" to "tutorials", "tutorials-and-examples" to "tutorials"
    )

    private fun mapSlug(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.lowercase().trim()
        SLUG_MAP[s]?.let { return it }
        val top = s.split('/', '_').firstOrNull()
        if (top != null && SLUG_MAP[top] != null) return SLUG_MAP[top]
        return when {
            "audio" in s || "sound" in s || "music" in s -> "audio"
            "plugin" in s || "tool" in s -> "plugins"
            "material" in s || "texture" in s -> "materials"
            "sprite" in s || "flipbook" in s || s == "2d" || s.startsWith("2d-") -> "sprites"
            "hdri" in s -> "hdri"
            "anim" in s -> "animations"
            "vfx" in s || "visual-effect" in s -> "vfx"
            s == "ui" || "user-interface" in s -> "ui"
            "game-system" in s -> "systems"
            "template" in s -> "templates"
            "tutorial" in s -> "tutorials"
            "3d" in s -> "3d"
            else -> null
        }
    }

    fun classifyFromJson(obj: JsonObject?): String {
        if (obj == null) return "other"
        val candidates = mutableListOf<String?>()
        candidates += (obj["listingType"] as? JsonPrimitive)?.contentOrNull
        candidates += (obj["listing_type"] as? JsonPrimitive)?.contentOrNull
        candidates += (obj["productType"] as? JsonPrimitive)?.contentOrNull
        (obj["category"] as? JsonObject)?.let { cat ->
            candidates += (cat["slug"] as? JsonPrimitive)?.contentOrNull
            candidates += (cat["path"] as? JsonPrimitive)?.contentOrNull
            candidates += (cat["name"] as? JsonPrimitive)?.contentOrNull
        }
        (obj["categories"] as? JsonArray)?.forEach { el ->
            when (el) {
                is JsonPrimitive -> candidates += el.contentOrNull
                is JsonObject -> {
                    candidates += (el["slug"] as? JsonPrimitive)?.contentOrNull
                    candidates += (el["name"] as? JsonPrimitive)?.contentOrNull
                }
                else -> {}
            }
        }
        for (c in candidates) {
            mapSlug(c)?.let { return it }
        }
        val title = (obj["title"] as? JsonPrimitive)?.contentOrNull ?: ""
        return classifyFromText(title)
    }

    fun classifyFromText(text: String): String {
        val s = text.lowercase()
        return when {
            Regex("\b(audio|sfx|sound|sounds|soundscapes?|music|voice|vocalizations?|announcer|foley|ambience)\b").containsMatchIn(s) -> "audio"
            Regex("\b(hdri|skybox)\b").containsMatchIn(s) -> "hdri"
            Regex("\b(vfx|niagara|visual effects?|particles?)\b").containsMatchIn(s) -> "vfx"
            Regex("\b(plugins?|toolkits?)\b").containsMatchIn(s) -> "plugins"
            Regex("\b(tutorials?)\b").containsMatchIn(s) -> "tutorials"
            Regex("\b(templates?)\b").containsMatchIn(s) -> "templates"
            Regex("\b(animations?|anim|mocap)\b").containsMatchIn(s) -> "animations"
            Regex("\b(sprites?|flipbooks?|2d|pixel art|icons?)\b").containsMatchIn(s) -> "sprites"
            Regex("\b(materials?|textures?|shaders?|pbr)\b").containsMatchIn(s) -> "materials"
            Regex("\b(ui|user interface|widgets?|hud)\b").containsMatchIn(s) -> "ui"
            Regex("\b(systems?)\b").containsMatchIn(s) -> "systems"
            Regex("\b(3d|models?|props?|mesh|meshes|characters?|environments?)\b").containsMatchIn(s) -> "3d"
            else -> "other"
        }
    }
}
