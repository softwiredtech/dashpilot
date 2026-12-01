package com.softwiredtech.dashpilot.datamodel.dash

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
enum class ManifestDisplaySetting {
    @SerialName("showPhoneBattery") SHOW_PHONE_BATTERY,
    @SerialName("showCarBattery") SHOW_CAR_BATTERY,
    @SerialName("showOdometer") SHOW_ODOMETER,
    @SerialName("alwaysOnBlindSpotMonitor") ALWAYS_ON_BLIND_SPOT_MONITOR,
    @SerialName("useImperial") USE_IMPERIAL,
    @SerialName("darkMode") DARK_MODE,
    @SerialName("renderQuality") RENDER_QUALITY,
    @SerialName("darkModeBackgroundGray") DARK_MODE_BACKGROUND_GRAY,
}

@Serializable
enum class ManifestRequirement {
    @SerialName("gpuCanvas") GPU_CANVAS,
}

// bus < 0: every bus whose DBC defines the message.
@Serializable(with = CanMessageRefSerializer::class)
data class CanMessageRef(val message: String, val bus: Int = -1)

// A manifest entry is either "Name" or { "message": "Name", "bus": 1 }.
object CanMessageRefSerializer : KSerializer<CanMessageRef> {
    override val descriptor = buildClassSerialDescriptor("CanMessageRef")

    override fun deserialize(decoder: Decoder): CanMessageRef {
        val element = (decoder as? JsonDecoder)?.decodeJsonElement()
            ?: throw SerializationException("canMessages needs JSON")
        if (element is JsonPrimitive) return CanMessageRef(element.content)
        val obj = element.jsonObject
        val message = obj["message"]?.jsonPrimitive?.content
            ?: throw SerializationException("canMessages entry needs a message")
        return CanMessageRef(message, obj["bus"]?.jsonPrimitive?.int ?: -1)
    }

    override fun serialize(encoder: Encoder, value: CanMessageRef) = encoder.encodeString(value.message)
}

class ManifestParseException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

@Serializable
data class DashboardManifest(
    val manifestVersion: Int,
    val id: String,
    val settings: Set<ManifestDisplaySetting>,
    val requires: Set<ManifestRequirement> = emptySet(),
    val canMessages: List<CanMessageRef> = emptyList(),
) {
    companion object {
        private val decoder = Json { ignoreUnknownKeys = true }

        fun parse(json: String): DashboardManifest {
            try {
                val manifest = decoder.decodeFromString<DashboardManifest>(json)
                if (manifest.manifestVersion != 1) {
                    throw ManifestParseException(
                        "Unsupported manifestVersion ${manifest.manifestVersion}; expected 1"
                    )
                }
                return manifest
            } catch (e: ManifestParseException) {
                throw e
            } catch (e: SerializationException) {
                throw ManifestParseException("Failed to parse dashboard manifest: ${e.message}", e)
            } catch (e: IllegalArgumentException) {
                throw ManifestParseException("Invalid dashboard manifest: ${e.message}", e)
            }
        }
    }
}
